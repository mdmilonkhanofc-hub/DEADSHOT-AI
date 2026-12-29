# Security policy

## Credential handling

- Never commit API keys, OAuth tokens, passwords, signing keys, or .env files.
- Do not log prompts or credential values.
- Provider keys are stored in an app-private AES-GCM encrypted vault using an Android Keystore key.
- Android backup is disabled in this foundation build because the vault key is device-bound.
- A saved key does not mean the provider is connected, eligible, within quota, or tested.
- Shared credentials must not be embedded in APKs; shared distribution requires a separately secured owner-operated relay.

## Execution security

- Imported repository, webpage, document, MCP, and model output are untrusted input.
- Models do not grant their own permissions.
- External side effects require a registered capability, Sentinel policy decision, and owner approval appropriate to risk.
- Success requires a real postcondition and persisted evidence.
- Unknown capabilities are denied; arbitrary shell execution is not exposed by this Android app.

Report vulnerabilities privately to the repository owner. Do not publish secrets or personal data in issues.
