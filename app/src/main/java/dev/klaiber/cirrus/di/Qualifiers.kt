package dev.klaiber.cirrus.di

import javax.inject.Qualifier

/** A [kotlinx.coroutines.CoroutineScope] that lives as long as the process. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/**
 * The HTTP client for github.com.
 *
 * Deliberately separate from the Ollama client: that one attaches the Ollama API key to every
 * request it makes, and that key must never be sent to a third-party host.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitHubHttp

/**
 * The HTTP client for the ElevenLabs API.
 *
 * Its own client for the same reason GitHub has one: the Ollama client attaches the Ollama key to
 * every request, and a text-to-speech vendor has no business receiving it. The ElevenLabs key
 * travels in `xi-api-key`, not `Authorization`, so it also cannot be mistaken for a bearer token
 * by anything downstream.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ElevenLabsHttp

/**
 * The HTTP client for Spotify.
 *
 * Its own again, for the reason every one of these has its own: no other service's key may travel
 * to it. This one carries an extra rule the others do not need — the bearer token is attached only
 * for api.spotify.com. The token endpoint at accounts.spotify.com authenticates with the PKCE
 * verifier in the form body, and sending an expired bearer token alongside it is how a refresh
 * fails with 401 at exactly the moment it is trying to fix a 401.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SpotifyHttp

/**
 * The client for hosts Cirrus has no account with.
 *
 * Attaches no credential at all, and that is the whole specification. Two things use it: the skills
 * registry, which needs none, and `download_file`, whose URL is chosen by the model from something
 * the user said. The second is why this is a qualifier rather than a shrug — every other client
 * here injects a credential holder and sets `Authorization` from it in an interceptor, so reusing
 * any one of them would send that service's key to an arbitrary host named in a chat message.
 *
 * Not the same client as [McpHttp], which also carries no credential of its own, because that one
 * disables the call timeout for a long-lived SSE stream. A download that never finishes is a hung
 * tool call in the middle of a turn, and it needs a deadline.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PlainHttp
