package com.deadshot.ai.core.github

import android.net.Uri
import android.util.Base64
import com.deadshot.ai.core.mcp.McpOAuthPinnedConnectionBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URLEncoder

data class GitHubIdentity(
    val login: String,
    val name: String?,
    val htmlUrl: String
)

data class GitHubRepository(
    val fullName: String,
    val defaultBranch: String,
    val private: Boolean,
    val htmlUrl: String,
    val description: String?
)

data class GitHubBranch(
    val name: String,
    val commitSha: String
)

data class GitHubCommit(
    val sha: String,
    val message: String,
    val htmlUrl: String
)

data class GitHubFile(
    val path: String,
    val sha: String,
    val content: String,
    val htmlUrl: String
)

data class GitHubWriteReceipt(
    val commitSha: String,
    val htmlUrl: String,
    val path: String
)

data class GitHubIssueReceipt(
    val number: Long,
    val htmlUrl: String,
    val title: String
)

data class GitHubIssueDetails(
    val number: Long,
    val title: String,
    val body: String,
    val state: String,
    val htmlUrl: String
)

data class GitHubPullRequestDetails(
    val number: Long,
    val title: String,
    val headBranch: String,
    val baseBranch: String,
    val state: String,
    val htmlUrl: String
)

data class GitHubPullRequestReceipt(
    val number: Long,
    val htmlUrl: String,
    val title: String
)

data class GitHubTreeEntry(
    val path: String,
    val type: String,
    val sha: String,
    val sizeBytes: Long?
)

data class GitHubCompareResult(
    val status: String,
    val aheadBy: Int,
    val behindBy: Int,
    val files: List<GitHubCompareFile>
)

data class GitHubCompareFile(
    val filename: String,
    val status: String,
    val additions: Int,
    val deletions: Int,
    val patch: String?
)


/**
 * Fixed-origin GitHub REST connector. Credentials are resolved only from the
 * encrypted app vault and are never returned or logged.
 */
class GitHubRestClient(
    private val tokenProvider: suspend () -> String?
) {
    suspend fun verifyIdentity(): GitHubIdentity {
        val json = requestJson("GET", "/user")
        return GitHubIdentity(
            login = json.getString("login"),
            name = json.optString("name").takeIf { it.isNotBlank() && it != "null" },
            htmlUrl = json.optString("html_url")
        )
    }

    suspend fun listRepositories(limit: Int = 50): List<GitHubRepository> {
        require(limit in 1..100)
        val json = requestArray("GET", "/user/repos?sort=updated&per_page=$limit")
        return (0 until json.length()).map { index ->
            val item = json.getJSONObject(index)
            GitHubRepository(
                fullName = item.getString("full_name"),
                defaultBranch = item.optString("default_branch", "main"),
                private = item.optBoolean("private"),
                htmlUrl = item.optString("html_url"),
                description = item.optString("description").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    suspend fun listBranches(owner: String, repository: String, limit: Int = 100): List<GitHubBranch> {
        validateRepo(owner, repository)
        require(limit in 1..100)
        val array = requestArray("GET", "/repos/$owner/$repository/branches?per_page=$limit")
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GitHubBranch(item.getString("name"), item.getJSONObject("commit").getString("sha"))
        }
    }

    /** Fetches one branch directly to verify its exact current head after creation. */
    suspend fun readBranch(owner: String, repository: String, branch: String): GitHubBranch {
        validateRepo(owner, repository)
        require(branch.isNotBlank() && branch.length <= 180 && !branch.contains("..")) {
            "GitHub branch name is invalid."
        }
        val encoded = URLEncoder.encode(branch, Charsets.UTF_8.name()).replace("+", "%20")
        val json = requestJson("GET", "/repos/$owner/$repository/branches/$encoded")
        return GitHubBranch(
            name = json.optString("name"),
            commitSha = json.getJSONObject("commit").optString("sha")
        )
    }

    suspend fun listCommits(
        owner: String,
        repository: String,
        branch: String,
        limit: Int = 30
    ): List<GitHubCommit> {
        validateRepo(owner, repository)
        require(branch.isNotBlank() && branch.length <= 160 && limit in 1..100)
        val ref = URLEncoder.encode(branch, Charsets.UTF_8.name())
        val array = requestArray("GET", "/repos/$owner/$repository/commits?sha=$ref&per_page=$limit")
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GitHubCommit(
                sha = item.getString("sha"),
                message = item.getJSONObject("commit").getJSONObject("message").optString(""),
                htmlUrl = item.optString("html_url")
            )
        }
    }

    suspend fun readFile(
        owner: String,
        repository: String,
        path: String,
        ref: String? = null
    ): GitHubFile {
        validateRepo(owner, repository)
        val safePath = encodedPath(path)
        val query = ref?.let { "?ref=" + URLEncoder.encode(it, Charsets.UTF_8.name()) }.orEmpty()
        val json = requestJson("GET", "/repos/$owner/$repository/contents/$safePath$query")
        require(json.optString("type") == "file") { "The GitHub path does not resolve to one file." }
        val encoded = json.getString("content").replace(Regex("\\s+"), "")
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        require(bytes.size <= MAX_FILE_BYTES) { "GitHub file exceeds the 1 MB mobile read limit." }
        return GitHubFile(
            path = json.getString("path"),
            sha = json.getString("sha"),
            content = String(bytes, Charsets.UTF_8),
            htmlUrl = json.optString("html_url")
        )
    }

    suspend fun writeFile(
        owner: String,
        repository: String,
        path: String,
        content: String,
        message: String,
        branch: String,
        existingSha: String? = null
    ): GitHubWriteReceipt {
        validateRepo(owner, repository)
        val safePath = encodedPath(path)
        require(content.length <= MAX_FILE_BYTES) { "GitHub file exceeds the 1 MB mobile write limit." }
        require(message.isNotBlank() && message.length <= 500)
        require(branch.isNotBlank() && branch.length <= 160)
        val body = JSONObject()
            .put("message", message)
            .put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            .put("branch", branch)
        if (!existingSha.isNullOrBlank()) body.put("sha", existingSha)
        val result = requestJson(
            method = "PUT",
            path = "/repos/$owner/$repository/contents/$safePath",
            payload = body
        )
        val commit = result.getJSONObject("commit")
        return GitHubWriteReceipt(
            commitSha = commit.getString("sha"),
            htmlUrl = commit.optString("html_url"),
            path = result.getJSONObject("content").getString("path")
        )
    }

    suspend fun createBranch(
        owner: String,
        repository: String,
        newBranch: String,
        sourceBranch: String
    ): GitHubBranch {
        validateRepo(owner, repository)
        validateBranchName(newBranch)
        require(sourceBranch.isNotBlank() && sourceBranch.length <= 160)
        val source = requestJson(
            "GET",
            "/repos/$owner/$repository/branches/" + Uri.encode(sourceBranch)
        )
        val sourceSha = source.getJSONObject("commit").getString("sha")
        val result = requestJson(
            "POST",
            "/repos/$owner/$repository/git/refs",
            JSONObject()
                .put("ref", "refs/heads/$newBranch")
                .put("sha", sourceSha)
        )
        return GitHubBranch(
            name = result.getString("ref").removePrefix("refs/heads/"),
            commitSha = result.getJSONObject("object").getString("sha")
        )
    }

    suspend fun listRepositoryTree(
        owner: String,
        repository: String,
        branch: String,
        limit: Int = 500
    ): List<GitHubTreeEntry> {
        validateRepo(owner, repository)
        require(branch.isNotBlank() && branch.length <= 160 && limit in 1..500)
        val branchJson = requestJson(
            "GET",
            "/repos/$owner/$repository/branches/" + Uri.encode(branch)
        )
        val treeSha = branchJson.getJSONObject("commit").getJSONObject("commit")
            .getJSONObject("tree").getString("sha")
        val tree = requestJson("GET", "/repos/$owner/$repository/git/trees/$treeSha?recursive=1")
        require(!tree.optBoolean("truncated", false)) {
            "GitHub truncated this repository tree. Narrow the branch or path before relying on the result."
        }
        val entries = tree.optJSONArray("tree") ?: JSONArray()
        require(entries.length() <= MAX_TREE_ENTRIES) {
            "Repository tree exceeds the 25,000 entry mobile safety limit."
        }
        return (0 until entries.length()).asSequence().map { index ->
            val item = entries.getJSONObject(index)
            GitHubTreeEntry(
                path = item.optString("path"),
                type = item.optString("type"),
                sha = item.optString("sha"),
                sizeBytes = if (item.has("size")) item.optLong("size") else null
            )
        }.filter { it.path.isNotBlank() }
            .take(limit)
            .toList()
    }

    suspend fun compareBranches(
        owner: String,
        repository: String,
        base: String,
        head: String
    ): GitHubCompareResult {
        validateRepo(owner, repository)
        require(base.isNotBlank() && base.length <= 160 && head.isNotBlank() && head.length <= 160)
        val endpoint = "/repos/$owner/$repository/compare/" +
            Uri.encode(base) + "..." + Uri.encode(head)
        val result = requestJson("GET", endpoint)
        val filesJson = result.optJSONArray("files") ?: JSONArray()
        require(filesJson.length() <= MAX_COMPARE_FILES) {
            "GitHub returned too many changed files for a mobile diff report."
        }
        val files = (0 until filesJson.length()).map { index ->
            val file = filesJson.getJSONObject(index)
            GitHubCompareFile(
                filename = file.optString("filename"),
                status = file.optString("status"),
                additions = file.optInt("additions"),
                deletions = file.optInt("deletions"),
                patch = file.optString("patch").takeIf { it.isNotBlank() && it != "null" }?.take(MAX_PATCH_CHARS)
            )
        }
        return GitHubCompareResult(
            status = result.optString("status"),
            aheadBy = result.optInt("ahead_by"),
            behindBy = result.optInt("behind_by"),
            files = files
        )
    }

    suspend fun createIssue(
        owner: String,
        repository: String,
        title: String,
        body: String
    ): GitHubIssueReceipt {
        validateRepo(owner, repository)
        require(title.isNotBlank() && title.length <= 256)
        require(body.length <= MAX_ISSUE_BODY_CHARS)
        val result = requestJson(
            "POST",
            "/repos/$owner/$repository/issues",
            JSONObject().put("title", title).put("body", body)
        )
        return GitHubIssueReceipt(
            number = result.getLong("number"),
            htmlUrl = result.getString("html_url"),
            title = result.getString("title")
        )
    }

    /** Reads back a newly created issue so the caller can verify exact persisted content. */
    suspend fun readIssue(
        owner: String,
        repository: String,
        number: Long
    ): GitHubIssueDetails {
        validateRepo(owner, repository)
        require(number > 0L)
        val result = requestJson("GET", "/repos/$owner/$repository/issues/$number")
        require(!result.has("pull_request")) { "The requested GitHub issue number resolves to a pull request." }
        return GitHubIssueDetails(
            number = result.getLong("number"),
            title = result.optString("title"),
            body = result.optString("body"),
            state = result.optString("state"),
            htmlUrl = result.optString("html_url")
        )
    }

    /** Reads back the exact pull request and its source/base refs after creation. */
    suspend fun readPullRequest(
        owner: String,
        repository: String,
        number: Long
    ): GitHubPullRequestDetails {
        validateRepo(owner, repository)
        require(number > 0L)
        val result = requestJson("GET", "/repos/$owner/$repository/pulls/$number")
        return GitHubPullRequestDetails(
            number = result.getLong("number"),
            title = result.optString("title"),
            headBranch = result.getJSONObject("head").optString("ref"),
            baseBranch = result.getJSONObject("base").optString("ref"),
            state = result.optString("state"),
            htmlUrl = result.optString("html_url")
        )
    }

    suspend fun listPullRequests(
        owner: String,
        repository: String,
        state: String = "open",
        limit: Int = 50
    ): List<GitHubPullRequestReceipt> {
        validateRepo(owner, repository)
        require(state in setOf("open", "closed", "all") && limit in 1..100)
        val array = requestArray(
            "GET",
            "/repos/$owner/$repository/pulls?state=$state&per_page=$limit"
        )
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GitHubPullRequestReceipt(
                number = item.getLong("number"),
                htmlUrl = item.getString("html_url"),
                title = item.optString("title")
            )
        }
    }

    suspend fun createPullRequest(
        owner: String,
        repository: String,
        title: String,
        body: String,
        head: String,
        base: String
    ): GitHubPullRequestReceipt {
        validateRepo(owner, repository)
        require(title.isNotBlank() && title.length <= 256)
        require(body.length <= MAX_ISSUE_BODY_CHARS)
        require(head.isNotBlank() && head.length <= 180 && base.isNotBlank() && base.length <= 180)
        val result = requestJson(
            "POST",
            "/repos/$owner/$repository/pulls",
            JSONObject()
                .put("title", title)
                .put("body", body)
                .put("head", head)
                .put("base", base)
        )
        return GitHubPullRequestReceipt(
            number = result.getLong("number"),
            htmlUrl = result.getString("html_url"),
            title = result.optString("title")
        )
    }

    private suspend fun requestJson(
        method: String,
        path: String,
        payload: JSONObject? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val response = request(method, path, payload)
        JSONObject(response)
    }

    private suspend fun requestArray(
        method: String,
        path: String
    ): JSONArray = withContext(Dispatchers.IO) {
        JSONArray(request(method, path, null))
    }

    /**
     * Blocking HttpURLConnection work is isolated on IO and made interruptible.
     * The owning coroutine's cancellation interrupts the worker; finally always
     * disconnects the socket so Stop does not leave a network operation running.
     */
    private suspend fun request(
        method: String,
        path: String,
        payload: JSONObject?
    ): String {
        val token = tokenProvider()?.trim()?.takeIf { it.length in 20..8_192 }
            ?: throw IllegalStateException("GitHub is not connected. Add a personal access token in Settings.")
        require(path.startsWith("/") && !path.startsWith("//")) { "GitHub API path is invalid." }
        val connection = McpOAuthPinnedConnectionBuilder()
            .openConnection(Uri.parse(API_ROOT + path)).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", API_VERSION)
            setRequestProperty("User-Agent", "DEADSHOT-AI-Android")
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            withContext(Dispatchers.IO) {
                runInterruptible {
                    if (payload != null) {
                        OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                            it.write(payload.toString())
                        }
                    }
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val bytes = stream?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (true) {
                            if (Thread.currentThread().isInterrupted) {
                                throw InterruptedException("GitHub request was cancelled.")
                            }
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_RESPONSE_BYTES) {
                                "GitHub API response exceeds the 2 MB mobile limit."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: ByteArray(0)
                    val text = String(bytes, Charsets.UTF_8)
                    if (status !in 200..299) {
                        val reason = runCatching { JSONObject(text).optString("message") }.getOrNull()
                        throw IllegalStateException(
                            "GitHub API request failed with HTTP $status: " +
                                reason?.take(300).orEmpty().ifBlank { "No error detail was supplied." }
                        )
                    }
                    text
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun validateRepo(owner: String, repository: String) {
        require(owner.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?"))) {
            "GitHub owner name is invalid."
        }
        require(repository.matches(Regex("[A-Za-z0-9_.-]{1,100}"))) {
            "GitHub repository name is invalid."
        }
    }

    private fun validateBranchName(value: String) {
        require(value.isNotBlank() && value.length <= 180 &&
            value.matches(Regex("[A-Za-z0-9._/-]+")) &&
            !value.startsWith("/") && !value.endsWith("/") &&
            !value.contains("..") && !value.contains("//") &&
            !value.endsWith(".lock", ignoreCase = true)
        ) { "GitHub branch name is invalid." }
    }

    private fun encodedPath(path: String): String {
        require(path.isNotBlank() && path.length <= 500 && !path.startsWith("/") && !path.contains("..")) {
            "GitHub file path is invalid."
        }
        val segments = path.split('/')
        require(segments.all { it.isNotBlank() && it != "." && it != ".." }) {
            "GitHub file path is invalid."
        }
        return segments.joinToString("/") { Uri.encode(it) }
    }

    private companion object {
        const val API_ROOT = "https://api.github.com"
        const val API_VERSION = "2022-11-28"
        const val TIMEOUT_MS = 15_000
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        const val MAX_FILE_BYTES = 1024 * 1024
        const val MAX_ISSUE_BODY_CHARS = 65_000
        const val MAX_TREE_ENTRIES = 25_000
        const val MAX_COMPARE_FILES = 300
        const val MAX_PATCH_CHARS = 24_000
    }
}
