package com.deadshot.ai.core.plugins

import android.content.Context
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpRuntimeMemoryBudget
import com.deadshot.ai.core.mcp.McpToolRisk
import com.deadshot.ai.core.mcp.PinnedDnsSslSocketFactory
import com.deadshot.ai.core.network.PublicInternetHostPolicy
import com.deadshot.ai.core.security.ApiKeyVault
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class NativeOpenApiParameter(
    val name: String,
    val location: String,
    val type: String,
    val required: Boolean,
    val description: String
)

internal data class NativeOpenApiOperation(
    val toolId: String,
    val operationId: String,
    val method: String,
    val path: String,
    val summary: String,
    val description: String,
    val parameters: List<NativeOpenApiParameter>,
    val bodyAllowed: Boolean,
    val bodyRequired: Boolean,
    val bodyProperties: Map<String, String> = emptyMap(),
    val bodyRequiredProperties: Set<String> = emptySet()
) {
    val isReadOnly: Boolean get() = method == "GET" || method == "HEAD"
}

internal data class NativeOpenApiDefinition(
    val manifest: PluginManifest,
    val baseUrl: String,
    val credentialId: String,
    val authHeaderName: String,
    val authPrefix: String,
    val operations: List<NativeOpenApiOperation>,
    val sourceJson: String,
    val allowPersonalData: Boolean
)

/** Bounded OpenAPI 3 JSON subset. No remote references or publisher code are executed. */
internal object NativeOpenApiSpecParser {
    private val methods = listOf("get", "head", "post", "put", "patch", "delete")
    private val parameterPattern = Regex("[A-Za-z_][A-Za-z0-9_-]{0,63}")
    private val operationPattern = Regex("[A-Za-z][A-Za-z0-9_.-]{0,79}")
    private val headerPattern = Regex("[A-Za-z0-9-]{1,64}")
    private val pathPattern = Regex("""\{([A-Za-z0-9_-]+)}""")
    private val scalarTypes = setOf("string", "integer", "number", "boolean")

    fun parse(raw: String, allowPersonalData: Boolean = false): NativeOpenApiDefinition {
        require(raw.isNotBlank() && raw.length <= MAX_SPEC_CHARS) { "OpenAPI JSON exceeds the 512 KiB import limit." }
        val root = JSONObject(raw)
        val specVersion = root.optString("openapi")
        require(specVersion.startsWith("3.0.") || specVersion.startsWith("3.1.")) {
            "Only OpenAPI 3.0.x and 3.1.x JSON documents are supported."
        }
        val info = root.getJSONObject("info")
        val title = info.optString("title").trim()
        require(title.isNotBlank() && title.length <= 100) { "OpenAPI info.title is required (maximum 100 characters)." }
        val publisher = info.optJSONObject("contact")?.optString("name")?.takeIf { it.isNotBlank() }?.take(160) ?: title
        val description = info.optString("description").ifBlank { "Owner-imported OpenAPI REST connector." }.take(900)
        val version = info.optString("version").takeIf { it.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+")) } ?: "1.0.0"

        val servers = root.optJSONArray("servers") ?: error("OpenAPI must declare one HTTPS server.")
        require(servers.length() == 1) { "Import one fixed server URL per connector; multiple or templated servers are not supported." }
        val baseUrl = servers.getJSONObject(0).getString("url").trim()
        require('{' !in baseUrl && '}' !in baseUrl) { "Resolve OpenAPI server URL variables before import." }
        val base = URI(baseUrl)
        require(base.isAbsolute && base.scheme.equals("https", true) && !base.host.isNullOrBlank()) {
            "The OpenAPI server must be an absolute HTTPS URL."
        }
        require(base.userInfo == null && base.query == null && base.fragment == null) {
            "Server URL cannot contain credentials, query strings or fragments."
        }
        require(PublicInternetHostPolicy.isPublicInternetHost(base.host)) {
            "Private, local and reserved API hosts are not allowed."
        }
        require(!OpenApiPathSafety.hasUnsafePathEncoding(base.rawPath.orEmpty()) &&
            base.path.orEmpty().split('/').none { it == "." || it == ".." }
        ) { "Server path contains an encoded separator, backslash or dot-segment." }

        val auth = parseAuth(root)
        val fingerprint = sha256(title.lowercase(Locale.ROOT) + "\n" + baseUrl.lowercase(Locale.ROOT)).take(16)
        val slug = title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48).ifBlank { "api" }
        val pluginId = "native.api.$slug.$fingerprint"
        val serverId = "native-api-$fingerprint"
        val paths = root.optJSONObject("paths") ?: error("OpenAPI document has no paths object.")
        require(paths.length() in 1..MAX_PATHS) { "OpenAPI must contain 1–64 paths." }

        val operations = mutableListOf<NativeOpenApiOperation>()
        val seenIds = mutableSetOf<String>()
        val keys = paths.keys()
        while (keys.hasNext()) {
            val path = keys.next()
            require(path.startsWith("/") && path.length <= 240 && '?' !in path && '#' !in path &&
                '\\' !in path && !OpenApiPathSafety.hasUnsafePathEncoding(path)
            ) { "Invalid OpenAPI path or encoded separator." }
            val withoutTemplates = pathPattern.replace(path, "")
            require('{' !in withoutTemplates && '}' !in withoutTemplates) {
                "OpenAPI path contains malformed or unsupported path-template braces."
            }
            // java.net.URI rejects OpenAPI's legal {parameter} template syntax.
            // Validate a structurally equivalent concrete path instead, while retaining
            // the original template for the operation allowlist and runtime substitution.
            val concretePath = pathPattern.replace(path, "openapi-path-parameter")
            require(path.split('/').none { it == "." || it == ".." } &&
                URI("https://openapi.invalid" + concretePath).path.split('/').none { it == "." || it == ".." }
            ) { "OpenAPI path contains a dot-segment." }
            val item = paths.getJSONObject(path)
            val shared = parseParameters(item.optJSONArray("parameters"))
            methods.forEach { method ->
                val operation = item.optJSONObject(method) ?: return@forEach
                validateOperationSecurity(root, operation)
                val operationId = operation.optString("operationId").trim()
                require(operationPattern.matches(operationId)) { "Each operation needs a valid operationId." }
                require(seenIds.add(operationId.lowercase(Locale.ROOT))) { "OpenAPI operationIds must be unique." }
                val merged = LinkedHashMap<Pair<String, String>, NativeOpenApiParameter>()
                shared.forEach { merged[it.location to it.name] = it }
                parseParameters(operation.optJSONArray("parameters")).forEach { merged[it.location to it.name] = it }
                val parameters = merged.values.toList()
                require(parameters.map { it.name }.distinct().size == parameters.size) {
                    "Path and query parameter names must be unique within an operation."
                }
                val placeholders = pathPattern.findAll(path).map { it.groupValues[1] }.toList()
                require(placeholders.distinct().size == placeholders.size) { "Repeated path variables are not supported." }
                val pathParameters = parameters.filter { it.location == "path" }
                require(placeholders.toSet() == pathParameters.map { it.name }.toSet() && pathParameters.all { it.required }) {
                    "Every path template variable needs one required path parameter."
                }
                val body = parseBody(operation.optJSONObject("requestBody"))
                operations += NativeOpenApiOperation(
                    toolId = "api.$fingerprint.$operationId",
                    operationId = operationId,
                    method = method.uppercase(Locale.ROOT),
                    path = path,
                    summary = operation.optString("summary").ifBlank { operationId }.take(160),
                    description = operation.optString("description").take(700),
                    parameters = parameters,
                    bodyAllowed = body.allowed,
                    bodyRequired = body.required,
                    bodyProperties = body.properties,
                    bodyRequiredProperties = body.requiredProperties
                )
                require(operations.size <= MAX_OPERATIONS) { "OpenAPI contains more than 64 supported operations." }
            }
        }
        require(operations.isNotEmpty()) { "No supported GET/HEAD/POST/PUT/PATCH/DELETE operations were found." }
        val permissions = buildSet {
            add("api.read")
            if (operations.any { !it.isReadOnly }) add("api.write")
            if (allowPersonalData) add("api.personal_data")
        }
        val manifest = PluginManifest(
            id = pluginId,
            displayName = title,
            description = description,
            publisher = publisher,
            version = version,
            category = "connectors",
            transport = PluginTransport.NATIVE_OPENAPI,
            serverId = serverId,
            endpointHost = base.host.lowercase(Locale.ROOT),
            toolIds = operations.map { it.toolId }.toSet(),
            requiredPermissionIds = permissions
        )
        manifest.validate()
        return NativeOpenApiDefinition(
            manifest, baseUrl, serverId, auth.first, auth.second, operations, raw, allowPersonalData
        )
    }

    /**
     * An operation may only repeat the single global API-key/Bearer requirement.
     * Anonymous overrides, OAuth scopes and alternate schemes are rejected so an
     * imported document cannot trick the host into silently dropping authentication.
     */
    private fun validateOperationSecurity(root: JSONObject, operation: JSONObject) {
        if (!operation.has("security")) return
        val globalArray = root.getJSONArray("security")
        val global = globalArray.getJSONObject(0)
        val globalNames = global.keys().asSequence().toSet()
        require(globalNames.size == 1) { "Exactly one global API-key/Bearer scheme is required." }
        val operationSecurity = operation.optJSONArray("security")
            ?: error("Operation security override is invalid.")
        require(operationSecurity.length() == 1) {
            "Per-operation anonymous or alternative security overrides are not supported."
        }
        val declared = operationSecurity.getJSONObject(0)
        require(declared.keys().asSequence().toSet() == globalNames) {
            "Each operation must use the exact same global API-key/Bearer security scheme."
        }
        val scopes = declared.optJSONArray(globalNames.single())
            ?: error("Operation security scopes are invalid.")
        require(scopes.length() == 0) {
            "OAuth scopes are not accepted by the API-key/Bearer-only native adapter."
        }
    }

    private fun parseAuth(root: JSONObject): Pair<String, String> {
        val security = root.optJSONArray("security") ?: error("A global API-key/Bearer security requirement is required.")
        require(security.length() == 1) { "Use exactly one global API-key/Bearer security requirement." }
        val requirement = security.optJSONObject(0) ?: error("Invalid OpenAPI security requirement.")
        val names = requirement.keys().asSequence().toList()
        require(names.size == 1) { "Exactly one API-key/Bearer security scheme is supported." }
        val declaredScopes = requirement.optJSONArray(names.single())
            ?: error("OpenAPI security requirement scopes are invalid.")
        require(declaredScopes.length() == 0) {
            "OAuth scopes are not accepted by the API-key/Bearer-only native adapter."
        }
        val scheme = root.optJSONObject("components")?.optJSONObject("securitySchemes")?.optJSONObject(names.single())
            ?: error("The global security scheme is not declared.")
        return when (scheme.optString("type")) {
            "apiKey" -> {
                require(scheme.optString("in") == "header") { "API keys in query strings or cookies are not supported." }
                val header = scheme.optString("name")
                require(headerPattern.matches(header) && header.lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS) {
                    "Unsafe API-key header name."
                }
                header to ""
            }
            "http" -> {
                require(scheme.optString("scheme").equals("bearer", true)) { "Only HTTP Bearer auth is supported." }
                "Authorization" to "Bearer "
            }
            else -> error("Only header API-key and HTTP Bearer authentication are supported.")
        }
    }

    private fun parseParameters(array: JSONArray?): List<NativeOpenApiParameter> {
        if (array == null) return emptyList()
        require(array.length() <= MAX_PARAMETERS) { "Too many OpenAPI parameters." }
        return (0 until array.length()).map { index ->
            val parameter = array.getJSONObject(index)
            val name = parameter.optString("name")
            val location = parameter.optString("in")
            require(parameterPattern.matches(name)) { "Invalid OpenAPI parameter name." }
            require(location == "path" || location == "query") {
                "Only scalar path/query parameters are supported; header/cookie parameters are rejected."
            }
            val schema = parameter.optJSONObject("schema") ?: error("Parameter '$name' needs an inline schema.")
            require(!hasReference(schema)) { "External/recursive schema references are not supported." }
            val type = schema.optString("type")
            require(type in scalarTypes) { "Parameter '$name' must use string/integer/number/boolean." }
            val required = parameter.optBoolean("required", false)
            if (location == "path") require(required) { "Path parameter '$name' must be required." }
            NativeOpenApiParameter(name, location, type, required, parameter.optString("description").take(240))
        }
    }

    private data class ParsedBody(
        val allowed: Boolean,
        val required: Boolean,
        val properties: Map<String, String>,
        val requiredProperties: Set<String>
    )

    private fun parseBody(requestBody: JSONObject?): ParsedBody {
        if (requestBody == null) return ParsedBody(false, false, emptyMap(), emptySet())
        val content = requestBody.optJSONObject("content") ?: error("Invalid requestBody content.")
        val media = content.optJSONObject("application/json") ?: error("Only application/json request bodies are supported.")
        val schema = media.optJSONObject("schema") ?: error("JSON requestBody needs an inline schema.")
        require(!hasReference(schema) && schema.optString("type") == "object") {
            "Only inline object-shaped JSON request bodies are supported."
        }
        val sourceProperties = schema.optJSONObject("properties") ?: JSONObject()
        require(sourceProperties.length() <= MAX_BODY_PROPERTIES) { "JSON requestBody has too many properties." }
        val properties = linkedMapOf<String, String>()
        val keys = sourceProperties.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            require(parameterPattern.matches(name)) { "JSON requestBody property name is invalid." }
            val propertySchema = sourceProperties.getJSONObject(name)
            require(!hasReference(propertySchema)) { "Recursive JSON requestBody properties are not supported." }
            val type = propertySchema.optString("type")
            require(type in scalarTypes) { "JSON requestBody property '$name' must use a scalar type." }
            properties[name] = type
        }
        val requiredArray = schema.optJSONArray("required") ?: JSONArray()
        val requiredProperties = (0 until requiredArray.length()).map { requiredArray.getString(it) }.toSet()
        require(properties.keys.containsAll(requiredProperties)) {
            "JSON requestBody required properties must exist in its inline properties object."
        }
        // This native adapter intentionally exposes only declared body properties.
        require(!schema.optBoolean("additionalProperties", false)) {
            "OpenAPI requestBody additionalProperties=true is outside the supported safe subset."
        }
        return ParsedBody(true, requestBody.optBoolean("required", false), properties, requiredProperties)
    }

    private fun hasReference(value: Any?): Boolean = when (value) {
        is JSONObject -> value.has("$" + "ref") || value.keys().asSequence().any { hasReference(value.opt(it)) }
        is JSONArray -> (0 until value.length()).any { hasReference(value.opt(it)) }
        else -> false
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private const val MAX_SPEC_CHARS = 512 * 1024
    private const val MAX_PATHS = 64
    private const val MAX_OPERATIONS = 64
    private const val MAX_PARAMETERS = 32
    private const val MAX_BODY_PROPERTIES = 64
    private val FORBIDDEN_HEADERS = setOf(
        "host", "content-length", "connection", "transfer-encoding", "cookie",
        "set-cookie", "origin", "referer", "proxy-authorization", "proxy-connection",
        "accept", "content-type", "user-agent", "mcp-session-id", "upgrade",
        "te", "trailer", "keep-alive"
    )
}

/** Encrypted owner-imported OpenAPI documents; API credentials remain in ApiKeyVault. */
class NativeOpenApiPluginCatalogSource(context: Context, private val vault: ApiKeyVault) : PluginCatalogSource {
    private val mutationMutex = Mutex()
    private val store = EncryptedRegistryDocumentStore(
        context.applicationContext,
        fileName = "native-openapi-plugins.v1.json.enc",
        keyAlias = "deadshot.native.openapi.registry.aes.v1"
    )

    override fun discover(): List<PluginManifest> = load().map { it.manifest }

    suspend fun importDocument(rawJson: String, apiKey: String, allowPersonalData: Boolean = false): PluginManifest {
        val definition = NativeOpenApiSpecParser.parse(rawJson, allowPersonalData)
        return mutationMutex.withLock {
            val current = load()
            require(current.none { it.manifest.id == definition.manifest.id }) {
                "This OpenAPI connector is already imported. Uninstall it before importing a replacement."
            }
            vault.put(definition.credentialId, apiKey)
            try {
                store.write(JSONArray().apply {
                    current.forEach { put(encode(it)) }
                    put(encode(definition))
                })
            } catch (failure: Exception) {
                // Credentials are removed if metadata persistence fails; no orphan secret survives.
                runCatching { vault.remove(definition.credentialId) }
                throw failure
            }
            definition.manifest
        }
    }

    internal fun find(pluginId: String): NativeOpenApiDefinition? = load().firstOrNull { it.manifest.id == pluginId }

    suspend fun remove(pluginId: String) = mutationMutex.withLock {
        val current = load()
        val found = current.firstOrNull { it.manifest.id == pluginId } ?: return@withLock
        // Remove the secret first. If registry persistence then fails, a disabled
        // manifest may remain for retry, but its credential is already unusable.
        vault.remove(found.credentialId)
        store.write(JSONArray().apply {
            current.filterNot { it.manifest.id == pluginId }.forEach { put(encode(it)) }
        })
    }

    private fun load(): List<NativeOpenApiDefinition> {
        val rows = store.read()
        require(rows.length() <= 32) { "The native OpenAPI registry is over capacity." }
        return (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            NativeOpenApiSpecParser.parse(row.getString("spec"), row.optBoolean("allowPersonalData", false))
        }
    }

    private fun encode(definition: NativeOpenApiDefinition) =
        JSONObject().put("spec", definition.sourceJson).put("allowPersonalData", definition.allowPersonalData)
}

/** Least-privilege grant mapping for one imported operation. */
internal object NativeOpenApiPermissionPolicy {
    /**
     * Read-only does not mean approval-free when a connector has explicitly
     * requested personal-data scope. The tool call still needs an exact,
     * per-invocation owner decision before personal content can leave the device.
     */
    fun requiresOwnerApproval(
        operation: NativeOpenApiOperation,
        manifestPermissions: Set<String>
    ): Boolean = !operation.isReadOnly || "api.personal_data" in manifestPermissions

    fun requiredForOperation(
        operation: NativeOpenApiOperation,
        manifestPermissions: Set<String>,
        sensitivity: DataSensitivity
    ): Set<String> {
        require(sensitivity != DataSensitivity.CONFIDENTIAL) {
            "Confidential data cannot be sent to an owner-imported external API connector."
        }
        require("api.read" in manifestPermissions) { "The owner-approved manifest is missing api.read." }
        val required = buildSet {
            add("api.read")
            if (!operation.isReadOnly) add("api.write")
            if (sensitivity == DataSensitivity.PERSONAL) add("api.personal_data")
        }
        require(manifestPermissions.containsAll(required)) {
            "The operation requires a permission outside the owner-approved manifest."
        }
        return required
    }
}

/** Generic API-key/Bearer OpenAPI runtime. Every remote response remains untrusted. */
class NativeOpenApiPluginRuntimeAdapter(
    private val catalog: NativeOpenApiPluginCatalogSource,
    private val vault: ApiKeyVault
) : PluginRuntimeAdapter {
    override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) {
        val definition = verify(manifest)
        require(approvedPermissionIds == definition.manifest.requiredPermissionIds) { "Exact API scopes need owner approval." }
        require(!vault.getForAdapter(definition.credentialId).isNullOrBlank()) { "Encrypted API key is unavailable." }
    }

    override suspend fun disable(manifest: PluginManifest) { verify(manifest) }

    override suspend fun uninstall(manifest: PluginManifest) {
        verify(manifest)
        catalog.remove(manifest.id)
    }

    override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> =
        verify(manifest).operations.map { operation ->
            McpAvailableTool(
                serverId = manifest.serverId,
                name = operation.toolId,
                description = (operation.summary + ". " + operation.description).trim().take(900),
                risk = if (operation.isReadOnly) McpToolRisk.READ_ONLY else McpToolRisk.HIGH_RISK,
                inputSchema = schema(operation)
            )
        }

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        runCatching {
            val operation = verify(manifest).operations.singleOrNull { it.toolId == toolId }
                ?: return@runCatching true
            NativeOpenApiPermissionPolicy.requiresOwnerApproval(
                operation = operation,
                manifestPermissions = manifest.requiredPermissionIds
            )
        }.getOrDefault(true)

    override fun requiredPermissionIds(
        manifest: PluginManifest,
        toolId: String,
        sensitivity: DataSensitivity
    ): Set<String> {
        val definition = verify(manifest)
        val operation = definition.operations.singleOrNull { it.toolId == toolId }
            ?: return emptySet()
        return NativeOpenApiPermissionPolicy.requiredForOperation(
            operation = operation,
            manifestPermissions = manifest.requiredPermissionIds,
            sensitivity = sensitivity
        )
    }

    override suspend fun invoke(
        manifest: PluginManifest,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt {
        val definition = verify(manifest)
        val operation = definition.operations.singleOrNull { it.toolId == toolId }
            ?: error("Operation is outside the imported OpenAPI allowlist.")
        require(arguments.toString().length in 2..MAX_ARGUMENT_CHARS) { "OpenAPI arguments exceed the request budget." }
        if (sensitivity == DataSensitivity.CONFIDENTIAL) throw SecurityException("Confidential data cannot leave the device.")
        if (sensitivity == DataSensitivity.PERSONAL) {
            require("api.personal_data" in manifest.requiredPermissionIds && ownerApproved) {
                "Personal-data transfer requires an explicit manifest scope and per-call owner approval."
            }
        }
        if (!operation.isReadOnly) require(ownerApproved) { "API mutations require exact owner approval." }

        val allowed = operation.parameters.map { it.name }.toSet() +
            (if (operation.bodyAllowed) setOf("body") else emptySet())
        require(arguments.keys().asSequence().all { it in allowed }) { "OpenAPI arguments contain undeclared fields." }
        operation.parameters.filter { it.required }.forEach { parameter ->
            require(arguments.has(parameter.name) && !arguments.isNull(parameter.name)) {
                "Required OpenAPI parameter '" + parameter.name + "' is missing."
            }
        }
        if (operation.bodyRequired) require(arguments.optJSONObject("body") != null) {
            "This operation requires an application/json object body."
        }

        val resolvedPath = OpenApiPathEncoder.resolve(operation.path, operation.parameters, arguments)
        val query = operation.parameters.filter {
            it.location == "query" && arguments.has(it.name) && !arguments.isNull(it.name)
        }.joinToString("&") { parameter ->
            encode(parameter.name) + "=" + encode(scalar(arguments.get(parameter.name), parameter))
        }
        val base = URI(definition.baseUrl)
        val fullPath = base.rawPath.orEmpty().trimEnd('/') + resolvedPath
        val authority = if (base.port > 0) base.host + ":" + base.port else base.host
        val url = buildString {
            append("https://").append(authority).append(if (fullPath.isBlank()) "/" else fullPath)
            if (query.isNotBlank()) append("?").append(query)
        }
        val target = URI(url)
        require(target.scheme.equals("https", true) && target.host.equals(manifest.endpointHost, true) &&
            target.userInfo == null && target.fragment == null) {
            "Resolved OpenAPI request escaped the approved HTTPS origin."
        }
        val token = requireNotNull(vault.getForAdapter(definition.credentialId)) { "API credential is missing." }
        require(token.isNotBlank() && token.none { it == '\r' || it == '\n' }) { "API credential is invalid." }
        val addresses = PublicInternetHostPolicy.resolvePublicDnsAddresses(target.host)
        val connection = (URL(url).openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply {
            sslSocketFactory = PinnedDnsSslSocketFactory(target.host, addresses, CONNECT_TIMEOUT_MS)
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            requestMethod = operation.method
            setRequestProperty("Accept", "application/json, text/plain")
            setRequestProperty(definition.authHeaderName, definition.authPrefix + token)
            setRequestProperty("User-Agent", "DEADSHOT-AI-Android/1.0")
        }
        try {
            val body = if (operation.bodyAllowed && arguments.has("body")) arguments.optJSONObject("body") else null
            if (body != null) {
                val bodyKeys = body.keys().asSequence().toSet()
                require(bodyKeys.all { it in operation.bodyProperties.keys }) {
                    "JSON request body contains undeclared properties."
                }
                require(bodyKeys.containsAll(operation.bodyRequiredProperties)) {
                    "JSON request body is missing one or more required properties."
                }
                operation.bodyProperties.forEach { (name, type) ->
                    if (body.has(name) && !body.isNull(name)) {
                        scalar(body.get(name), NativeOpenApiParameter(name, "body", type, name in operation.bodyRequiredProperties, ""))
                    }
                }
                val payload = body.toString().toByteArray(StandardCharsets.UTF_8)
                require(payload.size <= MAX_BODY_BYTES) { "OpenAPI JSON body exceeds 32 KiB." }
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(payload); it.flush() }
                payload.fill(0)
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.use(::readBounded).orEmpty()
            require(status in 200..299) { "OpenAPI request failed with HTTP $status; response body withheld." }
            McpRuntimeMemoryBudget.requireCharacters(response.length.toLong(), "OpenAPI plugin response")
            return PluginInvocationReceipt(
                pluginId = manifest.id, serverId = manifest.serverId, toolId = toolId,
                content = response.take(MAX_RESPONSE_CHARS), untrusted = true,
                completedAtEpochMillis = System.currentTimeMillis()
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun verify(manifest: PluginManifest): NativeOpenApiDefinition {
        manifest.validate()
        require(manifest.transport == PluginTransport.NATIVE_OPENAPI) { "Wrong transport for native OpenAPI adapter." }
        val current = requireNotNull(catalog.find(manifest.id)) { "Imported OpenAPI definition is unavailable." }
        require(current.manifest == manifest) { "OpenAPI manifest changed; re-import and review permissions." }
        return current
    }

    private fun schema(operation: NativeOpenApiOperation): JSONObject {
        val properties = JSONObject()
        val required = JSONArray()
        operation.parameters.forEach { p ->
            val item = JSONObject().put("type", p.type)
                .put("description", p.description.ifBlank { "OpenAPI " + p.location + " parameter." })
            if (p.type == "string") item.put("maxLength", MAX_PARAM_CHARS)
            properties.put(p.name, item)
            if (p.required) required.put(p.name)
        }
        if (operation.bodyAllowed) {
            val bodyProperties = JSONObject()
            val bodyRequired = JSONArray()
            operation.bodyProperties.forEach { (name, type) ->
                bodyProperties.put(name, JSONObject().put("type", type))
            }
            operation.bodyRequiredProperties.forEach { bodyRequired.put(it) }
            properties.put("body", JSONObject().put("type", "object")
                .put("description", "application/json body limited to the inline properties declared by OpenAPI.")
                .put("properties", bodyProperties)
                .put("required", bodyRequired)
                .put("additionalProperties", false))
            if (operation.bodyRequired) required.put("body")
        }
        return JSONObject().put("type", "object").put("properties", properties)
            .put("required", required).put("additionalProperties", false)
    }

    private fun scalar(value: Any, parameter: NativeOpenApiParameter): String {
        val valid = when (parameter.type) {
            "string" -> value is String
            "integer" -> value is Byte || value is Short || value is Int || value is Long
            "number" -> value is Number && value.toDouble().isFinite()
            "boolean" -> value is Boolean
            else -> false
        }
        require(valid) { "OpenAPI parameter '" + parameter.name + "' has the wrong scalar type." }
        val text = value.toString()
        require(text.isNotBlank() && text.length <= MAX_PARAM_CHARS && text.none { it == '\r' || it == '\n' }) {
            "OpenAPI parameter value is invalid or too long."
        }
        return text
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun readBounded(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_RESPONSE_BYTES) { "OpenAPI response exceeds 256 KiB." }
            output.write(buffer, 0, count)
        }
        val bytes = output.toByteArray()
        return try { String(bytes, StandardCharsets.UTF_8) } finally { bytes.fill(0); buffer.fill(0) }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_ARGUMENT_CHARS = 32 * 1024
        const val MAX_BODY_BYTES = 32 * 1024
        const val MAX_RESPONSE_BYTES = 256 * 1024
        const val MAX_RESPONSE_CHARS = 256 * 1024
        const val MAX_PARAM_CHARS = 2_048
    }
}

/** Reject path encodings that proxies and origin servers may normalize differently. */
internal object OpenApiPathSafety {
    private val encodedBoundary = Regex("(?i)%2e|%2f|%5c|%00|%25")
    fun hasUnsafePathEncoding(path: String): Boolean =
        '\\' in path || encodedBoundary.containsMatchIn(path)

    fun isSafeParameterSegment(value: String): Boolean =
        value.isNotBlank() &&
            value.length <= 2_048 &&
            value != "." &&
            value != ".." &&
            '/' !in value &&
            '\\' !in value &&
            '%' !in value &&
            value.none { it.isISOControl() }
}

private object OpenApiPathEncoder {
    private val pattern = Regex("""\{([A-Za-z0-9_-]+)}""")
    fun resolve(path: String, parameters: List<NativeOpenApiParameter>, args: JSONObject): String {
        val declared = parameters.filter { it.location == "path" }.associateBy { it.name }
        return pattern.replace(path) { match ->
            val name = match.groupValues[1]
            requireNotNull(declared[name]) { "Undeclared path parameter '$name'." }
            require(args.has(name) && !args.isNull(name)) { "Missing path parameter '$name'." }
            val raw = args.get(name)
            val value = when (raw) {
                is String -> raw
                is Number, is Boolean -> raw.toString()
                else -> error("Path parameter '$name' must be scalar.")
            }
            val typeMatches = when (declared.getValue(name).type) {
                "string" -> raw is String
                "integer" -> raw is Byte || raw is Short || raw is Int || raw is Long
                "number" -> raw is Number && raw.toDouble().isFinite()
                "boolean" -> raw is Boolean
                else -> false
            }
            require(typeMatches) { "Path parameter '$name' has the wrong scalar type." }
            require(OpenApiPathSafety.isSafeParameterSegment(value)) {
                "Path parameter '$name' must be one safe path segment without traversal or encoded separators."
            }
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
    }
}
