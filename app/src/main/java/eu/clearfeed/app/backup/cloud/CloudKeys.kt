package eu.clearfeed.app.backup.cloud

/**
 * How clearfeed introduces itself to the services. A service without an entry here is not offered.
 *
 * - Koofr: app.koofr.net > Preferences > Developer > OAuth applications. Koofr has no PKCE yet and allows the secret in public apps.
 * - Dropbox: App Console, access type "App folder", permissions files.metadata.read, files.content.read and files.content.write.
 * - Both need these ways back: eu.clearfeed.app://oauth/koofr or /dropbox, and the same with eu.clearfeed.app.debug for the test app.
 * - Google Drive: the app holds no key. A Google Cloud project needs the Drive API, the scope drive.file and an "Android" client
 *   for each package name and signing key. After that, set [GOOGLE_DRIVE] to true.
 */
object CloudKeys {
    const val KOOFR_ID = ""
    const val KOOFR_SECRET = ""
    const val DROPBOX_KEY = ""
    const val GOOGLE_DRIVE = false
}
