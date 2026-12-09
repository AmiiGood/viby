package com.sweetcode.viby.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.sweetcode.viby.model.Song
import com.sweetcode.viby.radio.CaimanApi
import com.sweetcode.viby.radio.EstacionCaiman
import com.sweetcode.viby.radio.RadioCaiman

/*
 * Cómo se vuelve MediaItem lo que suena. Vive aquí porque lo usan la app (al tocar
 * una canción o una estación) y el servicio (cuando lo pide Android Auto): las dos
 * vías tienen que dar exactamente el mismo item, o el historial, los favoritos y
 * Caimán FM dejarían de reconocer lo que suena.
 */

internal fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setUri(uri)
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(uri) // el loader extrae la carátula embebida de este archivo
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()

internal fun EstacionCaiman.toMediaItem(r: RadioCaiman): MediaItem =
    MediaItem.Builder()
        .setUri(r.stream)
        .setMediaId(CaimanApi.mediaId(slug, r.id))
        .apply { if (r.hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(nombre)
                .setArtist("${r.nombre} · Caimán FM")
                .setArtworkUri(portada?.let(Uri::parse))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .build()
        )
        .build()
