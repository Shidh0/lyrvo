package com.lyrvo.app.lyrics

import org.json.JSONObject

// org.json's optString turns JSON null into the text "null", so check isNull first.
internal fun JSONObject.strOrNull(key: String): String? =
    if (isNull(key)) null else getString(key)
