package dev.klaiber.cirrus

import dev.klaiber.cirrus.di.AppContainer

/** Gradle expands this resource for classes, tests and packaged builds alike. */
internal val cirrusVersion: String = AppContainer::class.java.getResourceAsStream("/cirrus-version.txt")
    ?.bufferedReader()?.use { it.readText().trim() }
    ?.takeIf { it.firstOrNull()?.isDigit() == true } ?: "development"

internal const val ALLOW_HTTP = true
