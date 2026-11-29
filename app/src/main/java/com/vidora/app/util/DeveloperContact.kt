package com.vidora.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Public contact details explicitly supplied by the developer for the user-facing About page. */
object DeveloperContact {
    const val NAME = "Shahriar Rahman"
    const val PHONE = "01874292574"
    const val EMAIL = "mdsahriar934@gmail.com"
    const val WHATSAPP_URL = "https://wa.me/8801874292574"
    const val EMAIL_URL = "mailto:mdsahriar934@gmail.com"
    fun open(context: Context, url: String) {
        if (url.startsWith(WHATSAPP_URL)) {
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)); return }
                catch (_: android.content.ActivityNotFoundException) { }
            }
        }
        try { context.startActivity(Intent(if (url.startsWith("mailto:")) Intent.ACTION_SENDTO else Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(context, if (url.startsWith("mailto:")) "Install an email app to send a message" else "No app can open this link", Toast.LENGTH_LONG).show() }
    }
}
