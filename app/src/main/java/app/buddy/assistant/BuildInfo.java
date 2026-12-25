package app.buddy.assistant;

/** Single source of the app version; read by build.sh, app/build.gradle.kts, and GitHub Actions. */
final class BuildInfo {
    static final String VERSION = "2.9.2";
    static final int VERSION_CODE = 562;

    private BuildInfo() {
    }
}
