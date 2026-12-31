# Security Policy

## Reporting a vulnerability

Please **do not open a public issue** for a security problem.

Report it privately through GitHub's [security advisory
form](https://github.com/klaibercore/cirrus/security/advisories/new). If that is unavailable to
you, email the maintainer address on the GitHub profile instead.

Include what you need to make the problem reproducible: the device and Android version, the app
version from Settings, the steps, and what you expected instead. A proof of concept helps but is
not required.

You will get an acknowledgement within **72 hours** and an assessment within **7 days**. If the
report is valid you will be credited in the advisory unless you ask otherwise.

## Supported versions

Cirrus is a single-track app. Only the latest release on `main` receives security fixes.

## What Cirrus does with your secrets

| Data | Android | Desktop |
| --- | --- | --- |
| Provider keys, GitHub, Spotify, MCP and voice credentials | Keystore-backed AES-GCM in DataStore | Plain JSON under the user account |
| Conversations and files | Room and private files | Local application data directory |

The active Ollama, OpenAI, Claude, custom or Modal service receives conversation context, including attachments,
OS family, selected tools and their results. Enabled agents and memory jobs can make requests
in the background. Switching endpoints clears the saved API credential and default model.
It does not isolate threads, agents or memory. Review those before changing providers.

For MCP, a token requires HTTPS. Changing a server address clears the token in the editor
and invalidates the discovery result. The HTTP transport refuses redirects. The legacy SSE
message channel must have the same origin as the stream. Tool annotations come from the
server. Connect only to servers you trust with the arguments sent to their tools.

Model requests reject redirects and URL credentials, require HTTPS for keys, and bind each key
to the same configuration snapshot as its destination. Android requires HTTPS for model
endpoints. Desktop supports keyless HTTP, which exposes traffic to network observers. Use
HTTPS across networks. Keep Modal proxy tokens scoped and rotate exposed keys.

Changing the destination invalidates queued catalogue and connection checks. An existing
request may already have reached its original destination. Inspect the address beside the
composer before sending a chat to a different provider. Setup only lists models. The settings
test can send a short generation and incur charges. Skipping setup discards unsaved keys.

The client limits individual stream lines to 8 MiB and regular JSON replies to 16 MiB.
A truncated or ambiguous tool call fails the turn. These checks complement the separate
tool permissions. They do not make a model or a third-party tool trustworthy.

Claude uses `x-api-key` on api.anthropic.com. OpenAI uses bearer authentication on
api.openai.com. OpenAI requests disable response storage. Cirrus keeps provider tool IDs
and reasoning replay items in memory for the active turn. Provider data policies still apply.

ChatGPT plan sign-in uses the system browser and a temporary HTTP listener bound only to
`127.0.0.1` on a random port. Cirrus checks OAuth state, PKCE, the signed OpenID token,
account binding and plan scope. Tokens go to OpenAI over HTTPS only. A UUID identifies
each installation. Android encrypts the session with the Keystore. Desktop stores it in
`chatgpt.session` in the user data directory, with owner-only permissions on POSIX.
Protect this directory from untrusted tools. Sign out to remove local tokens and request
revocation. If disconnected offline, revoke access in [ChatGPT settings](https://chatgpt.com/settings/usage).

Optional destinations include GitHub, Spotify, ElevenLabs, attached MCP servers, skills and
download hosts. Local tools can disclose data through their results. Installed launchers and
shortcuts can execute programs with your privileges. Only enable tools you trust.
Focus disables model tools and memory recall for a turn. It does not prevent provider logging,
manual exports, access by other processes running as your desktop user or background work
for other chats.

## Threat model

**In scope.** Anything that leaks a stored secret off-device, decrypts persisted data without the
Keystore, lets another app on the device read Cirrus's storage, sends conversation content
anywhere other than your configured host, or escalates a tool call beyond what the tool is scoped
to do.

**Out of scope.** Physical access to an unlocked, rooted device. Vulnerabilities in an inference service
or in a model's output — report those upstream. The fact that a language model can be talked into
saying something wrong; that is a property of language models, not a flaw in this client. Anything
requiring the user to paste a token into a field explicitly labelled as a token field.

## Hardening notes for contributors

- Never log a key, a token, or message content. Not even at `DEBUG`.
- New network destinations need a line in the table above and a mention in the README.
- A tool that writes anything (opens an issue, posts a review) must be behind an explicit,
  default-off user toggle, and must say in its description that it writes.
- `secrets.properties` and `local.properties` are gitignored. Keep it that way.

## Workspace and local playback

Workspace storage is shared across conversations and agents on this installation.
Review its contents before granting access or changing model providers. Chat cleanup
does not remove shared files. Desktop users should keep the application directory private.
Links and hidden paths are refused. Local processes with filesystem access remain trusted.

Preview serves a read-only in-memory snapshot of web assets inside `site/`. Each refresh
rotates the port and link. A URL is a capability. Avoid sharing it with untrusted apps.
Local HTML can run JavaScript, and browser navigation can leave the preview. Review
generated scripts before opening. Turn the server off to invalidate the link.

Soloist runs separately. Its WebSocket on port 9090 lacks authentication and origin checks.
Other local processes or browser pages may control it. Stop Soloist when finished, avoid
untrusted web pages during playback, and never expose its control port to the network.
