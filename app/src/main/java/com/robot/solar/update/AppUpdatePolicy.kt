package com.robot.solar.update

import com.robot.solar.network.http.dto.AppReleaseDto

data class UpdateDecision(
    val available: Boolean,
    val mandatory: Boolean
)

object AppUpdatePolicy {
    fun decide(currentVersionCode: Long, expectedChannel: String, release: AppReleaseDto): UpdateDecision =
        UpdateDecision(
            available = release.channel == expectedChannel && release.versionCode > currentVersionCode,
            mandatory = release.channel == expectedChannel && release.versionCode > currentVersionCode &&
                (release.mandatory || currentVersionCode < release.minSupportedVersionCode)
        )
}
