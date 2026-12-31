// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// The version is not written down here. A release gets it from the build on GitHub, which counts on from the last
// release (see dev/release-version.sh); a build on a developer's machine carries the version of the last release.
val kioVersionName: String = providers.gradleProperty("kioVersionName").orNull
    ?: providers.exec {
        commandLine("git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*.[0-9]*.[0-9]*", "--exclude", "*-*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().removePrefix("v").ifEmpty { "0.0.0" }

// The same arithmetic as in dev/release-version.sh: always rising, without a counter kept anywhere.
val kioVersionCode: Int = providers.gradleProperty("kioVersionCode").orNull?.toInt() ?: run {
    val parts = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-[a-z]+\.(\d+))?$""").matchEntire(kioVersionName)?.groupValues
        ?: error("kioVersionName '$kioVersionName' is no version like 1.2.3 or 1.2.3-feature.4")
    parts[1].toInt() * 1_000_000 + parts[2].toInt() * 10_000 + parts[3].toInt() * 100 + (parts[4].toIntOrNull() ?: 99)
}
extra["kioVersionName"] = kioVersionName
extra["kioVersionCode"] = kioVersionCode
