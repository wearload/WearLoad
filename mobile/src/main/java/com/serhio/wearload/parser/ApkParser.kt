package com.serhio.wearload.parser

import net.dongliu.apk.parser.ApkFile
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader

data class ApkInfo(val packageName: String, val targetSdk: Int?)

object ApkParser {

    fun parse(apkPath: String): ApkInfo? {
        try {
            ApkFile(File(apkPath)).use { apkFile ->
                val manifestXml = apkFile.manifestXml
                return parseManifestXml(manifestXml)
            }
        } catch (e: Exception) {
            // Log error
            e.printStackTrace()
        }
        return null
    }

    private fun parseManifestXml(xml: String): ApkInfo? {
        var packageName: String? = null
        var targetSdk: Int? = null

        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = true
            val xpp = factory.newPullParser()
            xpp.setInput(StringReader(xml))

            var eventType = xpp.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    if (xpp.name == "manifest") {
                        packageName = xpp.getAttributeValue(null, "package")
                    } else if (xpp.name == "uses-sdk") {
                        val sdkVersion = xpp.getAttributeValue("http://schemas.android.com/apk/res/android", "targetSdkVersion")
                        if (sdkVersion != null) {
                            targetSdk = sdkVersion.toIntOrNull()
                        }
                    }
                }
                eventType = xpp.next()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }

        return if (packageName != null) {
            ApkInfo(packageName, targetSdk)
        } else {
            null
        }
    }
}
