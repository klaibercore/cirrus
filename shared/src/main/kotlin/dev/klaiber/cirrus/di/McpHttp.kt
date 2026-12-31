package dev.klaiber.cirrus.di

import javax.inject.Qualifier

/** No default credential. Each MCP server supplies its own token. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class McpHttp
