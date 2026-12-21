/**
 * ============================================================================
 * PlayTube — Production Local Android Video Player (YouTube-Inspired UI/UX)
 * ============================================================================
 *
 * SETUP INSTRUCTIONS (Android Studio / Gradle Kotlin DSL):
 *
 * 1. Add the following dependencies to your module `build.gradle.kts`:
 *
 *    plugins {
 *        id("com.android.application")
 *        id("org.jetbrains.kotlin.android")
 *        id("org.jetbrains.kotlin.plugin.compose")
 *        id("com.google.devtools.ksp") // For Room compiler
 *    }
 *
 *    dependencies {
 *        // Jetpack Compose & Material 3
 *        implementation(platform("androidx.compose:compose-bom:2025.02.00"))
 *        implementation("androidx.compose.ui:ui")
 *        implementation("androidx.compose.ui:ui-graphics")
 *        implementation("androidx.compose.ui:ui-tooling-preview")
 *        implementation("androidx.compose.material3:material3")
 *        implementation("androidx.compose.material:material-icons-extended")
 *        implementation("androidx.activity:activity-compose:1.10.0")
 *        implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
 *        implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 *        implementation("androidx.documentfile:documentfile:1.0.1")
 *
 *        // AndroidX Media3 (ExoPlayer)
 *        val media3Version = "1.5.1"
 *        implementation("androidx.media3:media3-exoplayer:$media3Version")
 *        implementation("androidx.media3:media3-ui:$media3Version")
 *        implementation("androidx.media3:media3-common:$media3Version")
 *        implementation("androidx.media3:media3-session:$media3Version")
 *
 *        // Room Database
 *        val roomVersion = "2.6.1"
 *        implementation("androidx.room:room-runtime:$roomVersion")
 *        implementation("androidx.room:room-ktx:$roomVersion")
 *        ksp("androidx.room:room-compiler:$roomVersion")
 *
 *        // Preferences DataStore
 *        implementation("androidx.datastore:datastore-preferences:1.1.2")
 *    }
 *
 * 2. Add permissions & Picture-in-Picture support in `AndroidManifest.xml`:
 *
 *    <uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />
 *    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE"
 *        android:maxSdkVersion="32" />
 *
 *    <activity
 *        android:name=".MainActivity"
 *        android:exported="true"
 *        android:supportsPictureInPicture="true"
 *        android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation">
 *        <intent-filter>
 *            <action android:name="android.intent.action.MAIN" />
 *            <category android:name="android.intent.category.LAUNCHER" />
 *        </intent-filter>
 *    </activity>
 */
package com.playtube.localplayer

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Rational
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ============================================================================
// SECTION 1: DOMAIN MODELS & ENUMS
// ============================================================================

/**
 * Represents a video file discovered on the user's Android device via MediaStore
 * or manual DocumentTree folder selection.
 */
data class LocalVideo(
    val id: Long,
    val uri: Uri,
    val title: String,
    val fileName: String,
    val folderName: String,
    val folderPath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateAddedSec: Long,
    val isCustomFolderItem: Boolean = false
) {
    /** Human-readable resolution label (e.g. 4K, 1080p, 720p, 480p). */
    val resolutionLabel: String
        get() {
            val maxDim = max(width, height)
            val minDim = min(width, height)
            return when {
                maxDim >= 3840 || minDim >= 2160 -> "4K"
                maxDim >= 2560 || minDim >= 1440 -> "2K"
                maxDim >= 1920 || minDim >= 1080 -> "1080p"
                maxDim >= 1280 || minDim >= 720 -> "720p"
                maxDim >= 854 || minDim >= 480 -> "480p"
                minDim > 0 -> "${minDim}p"
                else -> "HD"
            }
        }

    /** Short file format extension (e.g. MP4, MKV, WEBM). */
    val formatExtension: String
        get() {
            val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
            if (ext.isNotBlank() && ext.length <= 5) return ext
            return mimeType.substringAfterLast('/').uppercase(Locale.US).ifBlank { "VIDEO" }
        }

    /** True if video is portrait or short-form (< 60s), suitable for Shorts feed priority. */
    val isShortForm: Boolean
        get() = (height > width && width > 0) || (durationMs in 1..60_000L)

    /** Formatted duration badge (e.g. "04:25" or "1:12:08"). */
    val formattedDuration: String
        get() = formatDurationMs(durationMs)

    /** Formatted file size (e.g. "142.8 MB", "1.4 GB"). */
    val formattedSize: String
        get() = formatFileSizeBytes(sizeBytes)
}

/** Represents a device directory acting like a YouTube Channel in Subscriptions/Folders. */
data class FolderChannel(
    val name: String,
    val path: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val accentColor: Color
)

enum class BottomNavTab(val label: String) {
    HOME("Home"),
    SHORTS("Shorts"),
    SUBSCRIPTIONS("Folders"),
    YOU("You")
}

enum class HomeFilterChip(val label: String) {
    ALL("All"),
    RECENTLY_PLAYED("Recently Played"),
    VIDEOS("Videos"),
    FOLDERS("Folders"),
    HIGH_RES("1080p / 4K")
}

enum class SortOption(val label: String) {
    RECENTLY_PLAYED("Recently Played"),
    DATE_ADDED("Date Added (Newest)"),
    NAME_ASC("Name (A - Z)"),
    DURATION_DESC("Duration (Longest)"),
    SIZE_DESC("File Size (Largest)")
}

@UnstableApi
enum class VideoResizeMode(val label: String, val mode: Int) {
    FIT("Fit Screen", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Stretch Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
}

data class MediaTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val isSelected: Boolean
)

// ============================================================================
// SECTION 2: ROOM DATABASE (HISTORY, PLAYBACK POSITION, LIKES, PLAYLISTS)
// ============================================================================

@Entity(tableName = "video_history")
data class VideoHistoryEntity(
    @PrimaryKey val videoUri: String,
    val title: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val lastPlayedTimestamp: Long,
    val isLiked: Boolean = false
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_videos",
    primaryKeys = ["playlistId", "videoUri"]
)
data class PlaylistVideoCrossRef(
    val playlistId: Long,
    val videoUri: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Dao
interface PlayTubeDao {
    @Query("SELECT * FROM video_history ORDER BY lastPlayedTimestamp DESC")
    fun observeAllHistory(): Flow<List<VideoHistoryEntity>>

    @Query("SELECT * FROM video_history WHERE videoUri = :uri LIMIT 1")
    suspend fun getHistoryByUri(uri: String): VideoHistoryEntity?

    @Upsert
    suspend fun upsertHistory(entry: VideoHistoryEntity)

    @Query("DELETE FROM video_history WHERE videoUri = :uri")
    suspend fun deleteHistoryEntry(uri: String)

    @Query("UPDATE video_history SET lastPlayedTimestamp = 0, lastPositionMs = 0")
    suspend fun clearWatchHistory()

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun clearPlaylistItems(playlistId: Long)

    @Query("SELECT * FROM playlist_videos ORDER BY addedAt DESC")
    fun observeAllPlaylistItems(): Flow<List<PlaylistVideoCrossRef>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addVideoToPlaylist(crossRef: PlaylistVideoCrossRef)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId AND videoUri = :videoUri")
    suspend fun removeVideoFromPlaylist(playlistId: Long, videoUri: String)
}

@Database(
    entities = [VideoHistoryEntity::class, PlaylistEntity::class, PlaylistVideoCrossRef::class],
    version = 1,
    exportSchema = false
)
abstract class PlayTubeDatabase : RoomDatabase() {
    abstract fun playTubeDao(): PlayTubeDao

    companion object {
        @Volatile
        private var INSTANCE: PlayTubeDatabase? = null

        fun getInstance(context: Context): PlayTubeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PlayTubeDatabase::class.java,
                    "playtube_local_db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

// ============================================================================
// SECTION 3: PREFERENCES DATASTORE (APP SETTINGS & CUSTOM FOLDERS)
// ============================================================================

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "playtube_prefs")

enum class ThemeModeOption(val label: String) {
    SYSTEM("System Default"),
    DARK("Dark Theme"),
    LIGHT("Light Theme")
}

data class AppSettings(
    val themeMode: ThemeModeOption = ThemeModeOption.DARK,
    val resumePlayback: Boolean = true,
    val autoPlayNext: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val customTreeUris: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList()
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val RESUME_PLAYBACK = booleanPreferencesKey("resume_playback")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val CUSTOM_TREE_URIS = stringSetPreferencesKey("custom_tree_uris")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            val themeName = prefs[Keys.THEME_MODE] ?: ThemeModeOption.DARK.name
            val theme = runCatching { ThemeModeOption.valueOf(themeName) }
                .getOrDefault(ThemeModeOption.DARK)
            val searchesRaw = prefs[Keys.RECENT_SEARCHES] ?: ""
            val searches = if (searchesRaw.isBlank()) emptyList() else searchesRaw.split("|")
            AppSettings(
                themeMode = theme,
                resumePlayback = prefs[Keys.RESUME_PLAYBACK] ?: true,
                autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
                defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
                customTreeUris = prefs[Keys.CUSTOM_TREE_URIS] ?: emptySet(),
                recentSearches = searches
            )
        }

    suspend fun setThemeMode(mode: ThemeModeOption) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setResumePlayback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RESUME_PLAYBACK] = enabled }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_SPEED] = speed }
    }

    suspend fun addCustomTreeUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_TREE_URIS] ?: emptySet()
            prefs[Keys.CUSTOM_TREE_URIS] = current + uriString
        }
    }

    suspend fun saveSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.RECENT_SEARCHES] ?: "")
                .split("|")
                .filter { it.isNotBlank() && !it.equals(trimmed, ignoreCase = true) }
            val updated = (listOf(trimmed) + current).take(8)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("|")
        }
    }
}

// ============================================================================
// SECTION 4: LOCAL MEDIASTORE SCANNER & MEMORY-SAFE THUMBNAIL ENGINE
// ============================================================================

class LocalMediaRepository(private val context: Context) {

    // Bounded in-memory LRU cache to keep memory usage low on budget Android devices
    private val thumbnailCache = object : LruCache<String, Bitmap>(36) {}

    /**
     * Scans device video storage via Android MediaStore API and any manually selected
     * Storage Access Framework (SAF) directory trees. Never accesses any network.
     */
    suspend fun scanAllLocalVideos(customTreeUris: Set<String>): List<LocalVideo> =
        withContext(Dispatchers.IO) {
            val resultList = mutableListOf<LocalVideo>()
            val seenUris = HashSet<String>()

            // 1. Query MediaStore.Video.Media
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val projection = buildList {
                add(MediaStore.Video.Media._ID)
                add(MediaStore.Video.Media.DISPLAY_NAME)
                add(MediaStore.Video.Media.TITLE)
                add(MediaStore.Video.Media.DURATION)
                add(MediaStore.Video.Media.SIZE)
                add(MediaStore.Video.Media.WIDTH)
                add(MediaStore.Video.Media.HEIGHT)
                add(MediaStore.Video.Media.MIME_TYPE)
                add(MediaStore.Video.Media.DATE_ADDED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
         
