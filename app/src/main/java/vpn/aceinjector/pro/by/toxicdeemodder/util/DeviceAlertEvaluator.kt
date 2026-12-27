package vpn.aceinjector.pro.by.toxicdeemodder.util

import vpn.aceinjector.pro.by.toxicdeemodder.data.model.DeviceInfo

/**
 * Pure, testable evaluator for Premium "New device sign-in alerts".
 * - Seeds the baseline silently on first fetch so existing devices never trigger false alarms.
 * - Flags newly added devices (other than this device) ONLY when the user is Premium
 *   and has "Alert new device added" enabled.
 * - Detects when this device was revoked/removed remotely from another device.
 */
object DeviceAlertEvaluator {
    data class Evaluation(
        val updatedKnownIds: Set<String>,
        val shouldPersistBaseline: Boolean,
        val newlyAddedDevice: DeviceInfo?,
        val currentDeviceRevoked: Boolean
    )

    fun evaluate(
        isPremium: Boolean,
        alertEnabled: Boolean,
        baselineSeeded: Boolean,
        knownDeviceIds: Set<String>,
        serverDevices: List<DeviceInfo>,
        currentDeviceId: String
    ): Evaluation {
        val serverIds = serverDevices.map { it.id }.filter { it.isNotBlank() }.toSet()

        if (!baselineSeeded) {
            return Evaluation(
                updatedKnownIds = serverIds,
                shouldPersistBaseline = serverIds.isNotEmpty(),
                newlyAddedDevice = null,
                currentDeviceRevoked = false
            )
        }

        val currentWasKnown = currentDeviceId.isNotBlank() && currentDeviceId in knownDeviceIds
        val currentMissing = currentDeviceId.isNotBlank() && currentDeviceId !in serverIds
        val currentRevoked = currentWasKnown && currentMissing

        val unknownOtherDevices = serverDevices.filter {
            it.id.isNotBlank() && it.id != currentDeviceId && it.id !in knownDeviceIds
        }

        val alertDevice = if (isPremium && alertEnabled && !currentRevoked) {
            unknownOtherDevices.firstOrNull()
        } else {
            null
        }

        // If alerts are off or user is free, silently merge new devices into baseline
        // so turning alerts on later only notifies about future sign-ins.
        val nextKnown = if (!isPremium || !alertEnabled) {
            knownDeviceIds + serverIds
        } else {
            // Keep unacknowledged alert device out until user dismisses or removes it.
            val merge = if (alertDevice != null) serverIds - alertDevice.id else serverIds
            val pruned = knownDeviceIds.intersect(serverIds)
            pruned + merge
        }

        return Evaluation(
            updatedKnownIds = nextKnown,
            shouldPersistBaseline = true,
            newlyAddedDevice = alertDevice,
            currentDeviceRevoked = currentRevoked
        )
    }
}
