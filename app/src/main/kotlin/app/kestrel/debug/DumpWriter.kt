package app.kestrel.debug

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import app.kestrel.core.DumpFormat
import app.kestrel.core.Kestrel
import app.kestrel.core.ScreenDump
import app.kestrel.core.ScreenNode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Écrit les dumps d'écran dans le stockage propre à l'app, lisible par adb :
 * `/sdcard/Android/data/app.kestrel/files/dumps/`.
 */
object DumpWriter {
    const val DIR_NAME = "dumps"

    fun directory(context: Context): File? = context.getExternalFilesDir(DIR_NAME)

    fun count(context: Context): Int = directory(context)?.listFiles { f -> f.extension == "txt" }?.size ?: 0

    fun write(context: Context, tree: ScreenNode, label: String?): File? = try {
        val dir = requireNotNull(directory(context)) { "Stockage indisponible" }
        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(now)
        val suffix = label?.let { "-" + it.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40) } ?: ""
        val file = File(dir, "dump-$stamp$suffix.txt")
        val header = linkedMapOf(
            "date" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(now),
            "instagram" to instagramVersion(context),
            "langue" to Locale.getDefault().toLanguageTag(),
            "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "appareil" to "${Build.MANUFACTURER} ${Build.MODEL}",
        )
        label?.let { header["étiquette"] = it }
        file.writeText(DumpFormat.write(ScreenDump(header, tree)))
        file
    } catch (e: Exception) {
        Log.e(Kestrel.LOG_TAG, "Échec de l'écriture du dump", e)
        null
    }

    fun instagramVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(Kestrel.INSTAGRAM_PACKAGE, 0).versionName ?: "?"
    } catch (_: PackageManager.NameNotFoundException) {
        "non installé"
    }
}
