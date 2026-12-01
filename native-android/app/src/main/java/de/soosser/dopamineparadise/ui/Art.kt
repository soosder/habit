package de.soosser.dopamineparadise.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import org.json.JSONObject

object ArtStore {
    var manifestJson by mutableStateOf<String?>(null)

    fun urlFor(artId: String): String? {
        val raw = manifestJson ?: return null
        return runCatching {
            JSONObject(raw).optJSONObject(artId)?.optString("url")?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}

@Composable
fun ArtImage(
    artId: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    fallback: (@Composable BoxScope.() -> Unit)? = null
) {
    val url = remember(ArtStore.manifestJson, artId) { ArtStore.urlFor(artId) }
    if (url == null) {
        Box(modifier) { fallback?.invoke(this) }
    } else {
        AsyncImage(
            model = url,
            contentDescription = contentDescription ?: artId,
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    }
}
