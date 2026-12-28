package com.thurble.editor.data

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.StringReader
import java.io.StringWriter

/** Konversi dua arah JSON <-> XML dengan atribut tipe (t=o|a|s|n|b|z) agar round-trip tepat. */
object JsonXml {

    fun toXml(root: JSONObject, rootName: String = "thurble"): String {
        val sw = StringWriter()
        val s = Xml.newSerializer()
        s.setOutput(sw)
        s.startDocument("UTF-8", true)
        write(s, rootName, root)
        s.endDocument()
        return sw.toString()
    }

    private fun write(s: XmlSerializer, tag: String, v: Any?) {
        s.startTag(null, tag)
        when (v) {
            is JSONObject -> {
                s.attribute(null, "t", "o")
                val keys = v.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    write(s, k, v.opt(k))
                }
            }
            is JSONArray -> {
                s.attribute(null, "t", "a")
                for (i in 0 until v.length()) write(s, "i", v.opt(i))
            }
            is Boolean -> { s.attribute(null, "t", "b"); s.text(v.toString()) }
            is Number -> { s.attribute(null, "t", "n"); s.text(v.toString()) }
            null -> s.attribute(null, "t", "z")
            else -> {
                if (v == JSONObject.NULL) {
                    s.attribute(null, "t", "z")
                } else {
                    s.attribute(null, "t", "s")
                    s.text(v.toString())
                }
            }
        }
        s.endTag(null, tag)
    }

    fun fromXml(text: String): JSONObject {
        val p = Xml.newPullParser()
        p.setInput(StringReader(text))
        var ev = p.eventType
        while (ev != XmlPullParser.START_TAG && ev != XmlPullParser.END_DOCUMENT) ev = p.next()
        require(ev == XmlPullParser.START_TAG) { "XML kosong" }
        return read(p) as? JSONObject ?: throw IllegalArgumentException("Akar XML bukan objek")
    }

    private fun read(p: XmlPullParser): Any {
        return when (p.getAttributeValue(null, "t") ?: "s") {
            "o" -> {
                val o = JSONObject()
                while (true) {
                    val ev = p.next()
                    if (ev == XmlPullParser.END_TAG || ev == XmlPullParser.END_DOCUMENT) break
                    if (ev == XmlPullParser.START_TAG) {
                        val name = p.name
                        o.put(name, read(p))
                    }
                }
                o
            }
            "a" -> {
                val a = JSONArray()
                while (true) {
                    val ev = p.next()
                    if (ev == XmlPullParser.END_TAG || ev == XmlPullParser.END_DOCUMENT) break
                    if (ev == XmlPullParser.START_TAG) a.put(read(p))
                }
                a
            }
            "n" -> {
                val t = p.nextText().trim()
                if (t.contains('.') || t.contains('e') || t.contains('E')) t.toDouble() else t.toLong()
            }
            "b" -> p.nextText().trim() == "true"
            "z" -> { p.nextText(); JSONObject.NULL }
            else -> p.nextText()
        }
    }
}
