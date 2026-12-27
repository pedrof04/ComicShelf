package app.comicshelf.core.archive

import android.util.Xml
import app.comicshelf.core.model.ComicInfo
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

internal object ComicInfoParser {
    fun parse(input: InputStream): ComicInfo {
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        val values = mutableMapOf<String, String>()
        var tag: String? = null
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> tag = parser.name
                XmlPullParser.TEXT -> tag?.let { values[it] = parser.text.trim() }
                XmlPullParser.END_TAG -> tag = null
            }
        }
        return ComicInfo(
            series = values["Series"]?.ifBlank { null },
            number = values["Number"]?.ifBlank { null },
            volume = values["Volume"]?.toIntOrNull(),
            title = values["Title"]?.ifBlank { null },
        )
    }
}
