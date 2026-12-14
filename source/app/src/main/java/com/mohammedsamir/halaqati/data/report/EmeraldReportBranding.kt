package com.mohammedsamir.halaqati.data.report

import android.graphics.BitmapFactory
import android.util.Base64

/** Branding travels with the revalidated draft. It is never an authorization receipt. */
internal data class EmeraldReportBranding(
    val circleName:String,
    val circleLogo:String?=null,
    val centerName:String?=null,
    val centerLogo:String?=null,
)

/** Only bounded, embedded JPEG/PNG images from the scoped organization row.
 * Do not follow URLs, load file paths, accept SVG or trust MIME declarations. */
internal object EmeraldLogoAsset {
    private const val MAX_ENCODED=350_000
    private const val MAX_DIMENSION=1024
    fun validated(raw:String?):String? {
        if(raw==null||raw.length>MAX_ENCODED)return null
        val mime=when {
            raw.startsWith("data:image/jpeg;base64,")->"image/jpeg"
            raw.startsWith("data:image/png;base64,")->"image/png"
            else->return null
        }
        val encoded=raw.substringAfter(',')
        if(encoded.isEmpty()||!encoded.matches(Regex("[A-Za-z0-9+/]+={0,2}")))return null
        val bytes=try{Base64.decode(encoded,Base64.NO_WRAP)}catch(_:IllegalArgumentException){return null}
        if(bytes.size !in 8..260_000)return null
        val jpeg=bytes[0]==0xff.toByte()&&bytes[1]==0xd8.toByte()&&bytes[2]==0xff.toByte()
        val png=bytes.take(8)==listOf(0x89.toByte(),0x50.toByte(),0x4e.toByte(),0x47.toByte(),0x0d.toByte(),0x0a.toByte(),0x1a.toByte(),0x0a.toByte())
        if((mime=="image/jpeg"&&!jpeg)||(mime=="image/png"&&!png))return null
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if(bounds.outMimeType!=mime||bounds.outWidth !in 1..MAX_DIMENSION||bounds.outHeight !in 1..MAX_DIMENSION)return null
        // A second decode rejects corrupted headers; bounded dimensions cap allocations.
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:return null
        bitmap.recycle()
        return "data:"+mime+";base64,"+Base64.encodeToString(bytes,Base64.NO_WRAP)
    }
}
