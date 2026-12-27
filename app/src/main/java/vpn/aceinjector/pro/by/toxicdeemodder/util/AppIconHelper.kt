package vpn.aceinjector.pro.by.toxicdeemodder.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import vpn.aceinjector.pro.by.toxicdeemodder.R

/**
 * Defines the 4 selectable launcher icons for ACE Injector Pro.
 * Switching icons is gated to ACE Premium users and uses manifest
 * `<activity-alias>` entries so deep links and `.acei` handlers stay intact.
 */
enum class AppIconOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val aliasSuffix: String,
    @DrawableRes val previewRes: Int,
    val backgroundHex: Long,
    val isPremiumOnly: Boolean
) {
    DEFAULT(
        id = "default",
        label = "Classic ACE",
        subtitle = "Original launcher icon",
        aliasSuffix = ".LauncherDefault",
        previewRes = R.drawable.ace_injector_icon,
        backgroundHex = 0xFF141226L,
        isPremiumOnly = false
    ),
    GOLD(
        id = "gold",
        label = "Obsidian Gold",
        subtitle = "Molten gold shield",
        aliasSuffix = ".LauncherGold",
        previewRes = R.drawable.ace_icon_gold_preview,
        backgroundHex = 0xFF0B111DL,
        isPremiumOnly = true
    ),
    CYBER(
        id = "cyber",
        label = "Cyber Neon",
        subtitle = "Prism cyan tunnel",
        aliasSuffix = ".LauncherCyber",
        previewRes = R.drawable.ace_icon_cyber_preview,
        backgroundHex = 0xFF071822L,
        isPremiumOnly = true
    ),
    CRIMSON(
        id = "crimson",
        label = "Crimson Carbon",
        subtitle = "Forged ruby stealth",
        aliasSuffix = ".LauncherCrimson",
        previewRes = R.drawable.ace_icon_crimson_preview,
        backgroundHex = 0xFF140808L,
        isPremiumOnly = true
    );

    fun componentName(packageName: String): ComponentName =
        ComponentName(packageName, "$packageName$aliasSuffix")

    companion object {
        fun fromId(id: String?): AppIconOption =
            entries.find { it.id.equals(id, ignoreCase = true) } ?: DEFAULT
    }
}

object AppIconHelper {
    /**
     * Enables the selected launcher `<activity-alias>` and disables the others
     * with `DONT_KILL_APP`. Returns true if applied without errors.
     */
    fun applyIcon(context: Context, target: AppIconOption): Boolean {
        val pm = context.packageManager
        val pkg = context.packageName
        return runCatching {
            AppIconOption.entries.forEach { option ->
                val state = if (option == target) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    option.componentName(pkg),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Reads which launcher alias is currently active according to PackageManager,
     * falling back to [fallbackId] if none is explicitly set yet.
     */
    fun currentActiveIcon(context: Context, fallbackId: String = AppIconOption.DEFAULT.id): AppIconOption {
        val pm = context.packageManager
        val pkg = context.packageName
        AppIconOption.entries.forEach { option ->
            val st = runCatching { pm.getComponentEnabledSetting(option.componentName(pkg)) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return option
            }
        }
        return AppIconOption.fromId(fallbackId)
    }
}
