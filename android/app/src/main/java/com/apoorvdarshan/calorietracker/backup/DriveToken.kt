package com.apoorvdarshan.calorietracker.backup

/**
 * Runs [action] with a token that works. Google's access tokens end after about an hour, so
 * [renew] is asked first; [stored] is only used when it has no answer, for example offline. When
 * Drive still refuses the token, a new one is tried once before the user has to sign in again.
 */
internal suspend fun <T> withDriveToken(
    stored: String?,
    renew: suspend (rejected: String?) -> String?,
    action: suspend (token: String) -> T,
): T {
    val token = renew(null) ?: stored ?: throw CloudBackupSignInRequiredException()
    try {
        return action(token)
    } catch (failure: CloudBackupDriveException) {
        if (failure.httpCode != 401) throw failure
    }
    val next = renew(token) ?: throw CloudBackupSignInRequiredException()
    try {
        return action(next)
    } catch (failure: CloudBackupDriveException) {
        throw if (failure.httpCode == 401) CloudBackupSignInRequiredException() else failure
    }
}
