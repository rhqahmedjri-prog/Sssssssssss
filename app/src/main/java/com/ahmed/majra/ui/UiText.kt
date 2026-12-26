package com.ahmed.majra.ui

import android.content.Context
import com.ahmed.majra.R
import com.ahmed.majra.data.DState
import com.ahmed.majra.engine.ErrorCode
import com.ahmed.majra.engine.SuggestedAction

/** All user-visible wording for states and errors. Every string is a resource (ar + en). */
object UiText {
    fun state(c: Context, state: String): String = c.getString(
        when (state) {
            DState.QUEUED -> R.string.state_queued
            DState.FETCHING -> R.string.state_fetching
            DState.DOWNLOADING -> R.string.state_downloading
            DState.MERGING -> R.string.state_merging
            DState.CONVERTING -> R.string.state_converting
            DState.SAVING -> R.string.state_saving
            DState.PAUSED -> R.string.state_paused
            DState.WAITING_NETWORK -> R.string.state_waiting_retry
            DState.DONE -> R.string.state_done
            else -> R.string.state_failed
        }
    )

    fun error(c: Context, code: ErrorCode): String = c.getString(
        when (code) {
            ErrorCode.UNSUPPORTED_SITE -> R.string.err_unsupported_site
            ErrorCode.PRIVATE -> R.string.err_private
            ErrorCode.LOGIN_REQUIRED -> R.string.err_login_required
            ErrorCode.AGE_RESTRICTED -> R.string.err_age_restricted
            ErrorCode.GEO_BLOCKED -> R.string.err_geo_blocked
            ErrorCode.LIVE_NOT_FINISHED -> R.string.err_live_not_finished
            ErrorCode.BOT_CHECK -> R.string.err_bot_check
            ErrorCode.NO_INTERNET -> R.string.err_no_internet
            ErrorCode.TIMEOUT -> R.string.err_timeout
            ErrorCode.DISK_FULL -> R.string.err_disk_full
            ErrorCode.NAME_TOO_LONG -> R.string.err_name_too_long
            ErrorCode.STORAGE_DENIED -> R.string.err_storage_denied
            ErrorCode.DRM -> R.string.err_drm
            ErrorCode.UNAVAILABLE -> R.string.err_unavailable
            ErrorCode.PLAYLIST_NOT_SUPPORTED -> R.string.err_playlist_not_supported
            ErrorCode.OUTDATED_ENGINE -> R.string.err_outdated_engine
            ErrorCode.ENGINE_INIT -> R.string.err_engine_init
            ErrorCode.OUTPUT_INVALID -> R.string.err_output_invalid
            ErrorCode.UNKNOWN -> R.string.err_unknown
        }
    )

    /** One short suggested next step, or null when "Retry" is enough. */
    fun hint(c: Context, code: ErrorCode): String? = when (code.action) {
        SuggestedAction.UPDATE_ENGINE -> c.getString(R.string.hint_update_engine)
        SuggestedAction.COOKIES -> c.getString(R.string.hint_cookies_soon)
        SuggestedAction.FREE_SPACE -> c.getString(R.string.hint_free_space)
        SuggestedAction.OPEN_SETTINGS -> c.getString(R.string.hint_storage_settings)
        else -> null
    }

    fun codeOrUnknown(name: String?): ErrorCode =
        ErrorCode.entries.firstOrNull { it.name == name } ?: ErrorCode.UNKNOWN
}
