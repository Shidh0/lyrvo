package com.lyrvo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lyrvo.app.lyrics.Outcome
import com.lyrvo.app.lyrics.ProviderReport
import com.lyrvo.app.lyrics.TrackQuery

/** Shown instead of lyrics: explains what was searched and what each source answered. */
@Composable
fun NoLyricsView(
    query: TrackQuery,
    reports: List<ProviderReport>,
    error: Boolean,
    onRetry: () -> Unit,
    onSearch: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
    ) {
        item {
            Column {
                Text(
                    if (error) "Couldn't get lyrics" else "No lyrics found",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    hint(query, reports, error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(onClick = onRetry) { Text("Try again") }
                    OutlinedButton(onClick = onSearch) { Text("Search manually") }
                }
            }
        }
        item {
            Column(Modifier.padding(top = 24.dp)) {
                Text("Searched for", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Title: ${query.title.ifBlank { "(empty)" }}\n" +
                        "Artist: ${query.artist.ifBlank { "(empty)" }}\n" +
                        "Album: ${query.album.ifBlank { "(empty)" }}\n" +
                        "Length: ${query.durationSec} s",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        item {
            Text(
                "Sources",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
            )
        }
        if (reports.isEmpty()) {
            item { Text("No lyrics source is turned on.") }
        }
        items(reports) { ReportRow(it) }
    }
}

@Composable
internal fun ReportRow(r: ProviderReport) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                r.provider,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${label(r.outcome)} · ${r.ms} ms",
                style = MaterialTheme.typography.bodyMedium,
                color = if (r.outcome == Outcome.ERROR) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (r.detail.isNotBlank()) {
            Text(
                r.detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (r.outcome == Outcome.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun label(o: Outcome): String = when (o) {
    Outcome.WORD -> "word-synced"
    Outcome.LINE -> "line-synced"
    Outcome.PLAIN -> "plain text only"
    Outcome.NOT_FOUND -> "not found"
    Outcome.ERROR -> "error"
}

private fun hint(q: TrackQuery, reports: List<ProviderReport>, error: Boolean): String = when {
    reports.isEmpty() -> "All lyric sources are turned off."
    q.artist.isBlank() ->
        "This file has no artist tag, so only a title-only lookup was possible (it needs the song length to match). Adding the artist tag usually fixes this."
    error && reports.all { it.outcome == Outcome.ERROR } ->
        "Every source failed. Check your connection, then try again."
    error -> "Some sources failed and the others had nothing. Try again in a moment."
    else ->
        "No source had this song, or its spelling differs from your tags. Compare the title and artist below with how the song is usually written."
}
