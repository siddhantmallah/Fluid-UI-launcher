package app.kite.launcher.data

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Third-party icon packs in the common launcher format (ADW / Nova / Apex / Lawnchair): each pack ships an
 * appfilter.xml mapping app components to its drawables. Apps the pack doesn't cover keep their own icon.
 */
object IconPacks {
    data class Pack(val packageName: String, val label: String)

    private val actions = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.fede.launcher.THEME_ICONPACK",
        "app.lawnchair.icons.THEMED_ICON",
    )

    @SuppressLint("QueryPermissionsNeeded")
    fun installed(context: Context): List<Pack> {
        val pm = context.packageManager
        return actions.flatMap { action -> runCatching { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }.getOrDefault(emptyList()) }
            .map { it.activityInfo.packageName }
            .distinct()
            .mapNotNull { pkg ->
                runCatching { Pack(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()) }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
    }

    /** component "pkg/full.Class" → drawable name, plus "pkg" → first drawable for that app. */
    private class Filter(val byComponent: Map<String, String>, val byPackage: Map<String, String>)

    private val filters = ConcurrentHashMap<String, Filter>()

    fun clear() = filters.clear()

    /** The pack's icon for [component], or null if the pack doesn't have one. */
    fun drawableFor(context: Context, pack: String, component: ComponentName, densityDpi: Int): Drawable? = runCatching {
        val filter = filters.getOrPut(pack) { load(context, pack) }
        val name = filter.byComponent["${component.packageName}/${component.className}"]
            ?: filter.byPackage[component.packageName]
            ?: return null
        val res = context.packageManager.getResourcesForApplication(pack)
        @SuppressLint("DiscouragedApi")
        val id = res.getIdentifier(name, "drawable", pack)
        if (id == 0) null else ResourcesCompat.getDrawableForDensity(res, id, densityDpi, null)
    }.getOrNull()

    @SuppressLint("DiscouragedApi")
    private fun load(context: Context, pack: String): Filter {
        val res = context.packageManager.getResourcesForApplication(pack)
        val xmlId = res.getIdentifier("appfilter", "xml", pack)
        val parser: XmlPullParser = if (xmlId != 0) {
            res.getXml(xmlId)
        } else {
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "UTF-8") }
        }
        val byComponent = HashMap<String, String>()
        val byPackage = HashMap<String, String>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "item") {
                val component = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (component != null && drawable != null) {
                    // "ComponentInfo{com.app/com.app.Main}" (class may be relative: ".Main")
                    val inner = component.substringAfter('{', component).substringBefore('}')
                    val pkg = inner.substringBefore('/')
                    var cls = inner.substringAfter('/', "")
                    if (cls.startsWith(".")) cls = pkg + cls
                    if (pkg.isNotEmpty()) {
                        if (cls.isNotEmpty()) byComponent["$pkg/$cls"] = drawable
                        byPackage.putIfAbsent(pkg, drawable)
                    }
                }
            }
            parser.next()
        }
        return Filter(byComponent, byPackage)
    }
}
