package com.tobus

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enforces the package dependency direction (`core` <- `data/model` <- `data` <- `map` <-
 * `notifications`/`launcher`/`widget` <- `ui` <- `app` <- root) and blocks new source files
 * over 1,000 lines. Exception lists below may only shrink over time.
 */
class ArchitectureTest {

    private companion object {
        const val MAX_FILE_LINES = 1_000

        /**
         * Layer order: lower numbers must not depend on higher numbers.
         * Siblings at level 4 (`notifications`, `launcher`, `widget`) stay acyclic except the
         * declared `notifications` <-> `widget` pair.
         */
        val LAYER_PREFIXES: List<Pair<String, Int>> = listOf(
            "core" to 0,
            "util" to 0,
            "data/model" to 1,
            "data" to 2,
            "map" to 3,
            "notifications" to 4,
            "launcher" to 4,
            "widget" to 4,
            "ui" to 5,
            "app" to 6,
            "." to 7,
        )

        /** Packages allowed to name `MainActivity` to open the app from launchers, notifications, or widgets. */
        val MAIN_ACTIVITY_OPENERS = setOf("launcher", "notifications", "widget")

        /** Android requires widget configure Activities in `widget/`, where they host Compose `ui/` screens. */
        val WIDGET_CONFIGURE_ACTIVITIES = setOf(
            "widget/BusMapWidgetConfigureActivity.kt",
            "widget/StopArrivalsWidgetConfigureActivity.kt",
        )

        /** `WidgetMiniatures` is the sole bridge between widgets and `ui/illustration` / `ui/theme`. */
        val WIDGET_MINIATURES_ALLOWED_TARGETS = setOf("ui/illustration", "ui/theme")

        /**
         * Existing files over 1,000 lines as of Phase 7. This list may only shrink as later phases
         * split these files; never add new files here.
         */
        val LEGACY_FILES_OVER_1000_LINES = setOf(
            "MainActivity.kt",
            "data/model/fleet/GttFleetAnalyzer.kt",
            "data/preferences/ToBusPreferences.kt",
            "data/realtime/GttRealtimeRepository.kt",
            "data/realtime/merge/GttVehicleMergeEngine.kt",
            "data/timetable/GtfsStaticScheduleAndSearch.kt",
            "data/timetable/GttStaticRouteStore.kt",
            "map/TransitMapBitmapRenderer.kt",
            "ui/arrivalalerts/QuickOneShotAlertDialog.kt",
            "ui/arrivalalerts/StopArrivalAlertEditorSheet.kt",
            "ui/arrivalalerts/StopArrivalAlertsScreen.kt",
            "ui/glass/DynamicIslandMorph.kt",
            "ui/icons/ToBusIcons.kt",
            "ui/illustration/InteractiveVehicleBadge.kt",
            "ui/linepicker/LinePickerSheet.kt",
            "ui/map/MapScreenLinePill.kt",
            "ui/map/MapScreenTopBar.kt",
            "ui/map/maplibre/InteractiveTurinMap.kt",
            "ui/map/maplibre/MapLibreOverlayAssets.kt",
            "ui/onboarding/OnboardingHaptics.kt",
            "ui/onboarding/OnboardingValidator.kt",
            "ui/settings/SettingsScreen.kt",
            "ui/timetable/StopLineTimetableDialog.kt",
            "ui/vehiclecard/VehicleCard.kt",
            "ui/widgetconfig/WidgetMapConfigurator.kt",
        )

        val BLOCK_COMMENT_REGEX = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val LINE_COMMENT_REGEX = Regex("//[^\\n]*")
        val TRIPLE_STRING_REGEX = Regex("\"\"\".*?\"\"\"", RegexOption.DOT_MATCHES_ALL)
        val STRING_REGEX = Regex("\"(?:\\\\.|[^\"\\\\\\n])*\"")
        val IMPORT_REGEX = Regex("^import\\s+com\\.tobus\\.([a-zA-Z0-9_.*]+)", RegexOption.MULTILINE)
        val QUALIFIED_REF_REGEX = Regex("\\bcom\\.tobus\\.([a-z0-9_.]+\\.[A-Za-z_]\\w*)")
    }

    private fun mainSourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/tobus"),
            File("app/src/main/java/com/tobus"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/java/com/tobus from ${File(".").absolutePath}")
    }

    private fun allMainKotlinFiles(root: File): List<Pair<String, File>> = root
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .map { file -> file.relativeTo(root).invariantSeparatorsPath to file }
        .sortedBy { it.first }
        .toList()

    private fun packageDirOf(relPath: String): String =
        relPath.substringBeforeLast('/', missingDelimiterValue = ".")

    private fun layerOf(pkgDir: String): Int =
        LAYER_PREFIXES.firstOrNull { (prefix, _) ->
            pkgDir == prefix || (prefix != "." && pkgDir.startsWith("$prefix/"))
        }?.second ?: error("Unknown package layer: $pkgDir")

    private fun stripCommentsAndStrings(source: String): String {
        val withoutBlock = BLOCK_COMMENT_REGEX.replace(source, " ")
        val withoutLine = LINE_COMMENT_REGEX.replace(withoutBlock, " ")
        val withoutTriple = TRIPLE_STRING_REGEX.replace(withoutLine, "\"\"")
        return STRING_REGEX.replace(withoutTriple, "\"\"")
    }

    private fun splitTarget(ref: String, knownPackages: Set<String>): Pair<String, String> {
        val parts = ref.split('.')
        for (i in parts.size downTo 1) {
            val candidate = parts.subList(0, i).joinToString("/")
            if (candidate in knownPackages) {
                return candidate to parts.subList(i, parts.size).joinToString(".")
            }
        }
        return "." to ref
    }

    private fun isDeclaredException(
        relPath: String,
        fromPkg: String,
        targetPkg: String,
        symbol: String,
    ): Boolean {
        if (targetPkg == "." && symbol == "MainActivity" && fromPkg in MAIN_ACTIVITY_OPENERS) {
            return true
        }
        if (relPath in WIDGET_CONFIGURE_ACTIVITIES && (targetPkg == "ui" || targetPkg.startsWith("ui/"))) {
            return true
        }
        if (relPath == "widget/WidgetMiniatures.kt" && targetPkg in WIDGET_MINIATURES_ALLOWED_TARGETS) {
            return true
        }
        // Temporary exception: disappears in Phase 9 when repository receives service state via callback.
        if (relPath == "data/realtime/MatoLiveOverlay.kt" &&
            targetPkg == "notifications" &&
            symbol == "StopArrivalLiveTrackingService"
        ) {
            return true
        }
        return false
    }

    @Test
    fun `dependencies flow only from upper layers to lower layers`() {
        val root = mainSourceRoot()
        val files = allMainKotlinFiles(root)
        assertTrue("Expected Kotlin sources under ${root.path}", files.isNotEmpty())
        val knownPackages = files.mapTo(HashSet()) { packageDirOf(it.first) }

        val violations = mutableListOf<String>()
        for ((relPath, file) in files) {
            val fromPkg = packageDirOf(relPath)
            val fromLayer = layerOf(fromPkg)
            val clean = stripCommentsAndStrings(file.readText())

            val refs = LinkedHashSet<String>()
            for (match in IMPORT_REGEX.findAll(clean)) {
                refs.add(match.groupValues[1])
            }
            val body = clean.lineSequence()
                .filterNot { it.startsWith("import ") || it.startsWith("package ") }
                .joinToString("\n")
            for (match in QUALIFIED_REF_REGEX.findAll(body)) {
                refs.add(match.groupValues[1])
            }

            for (ref in refs) {
                val (targetPkg, symbol) = splitTarget(ref, knownPackages)
                if (targetPkg == "." && (symbol == "R" || symbol == "BuildConfig")) continue
                if (targetPkg == fromPkg) continue
                val targetLayer = layerOf(targetPkg)
                if (fromLayer < targetLayer && !isDeclaredException(relPath, fromPkg, targetPkg, symbol)) {
                    violations.add("$relPath ($fromPkg L$fromLayer) -> $targetPkg (L$targetLayer): $symbol")
                }
            }
        }

        assertTrue(
            "Wrong-direction layer dependencies found:\n" + violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    @Test
    fun `non-ui packages have no dependency cycles except notifications and widget`() {
        val root = mainSourceRoot()
        val files = allMainKotlinFiles(root)
        val knownPackages = files.mapTo(HashSet()) { packageDirOf(it.first) }
        val graph = HashMap<String, MutableSet<String>>()

        for ((relPath, file) in files) {
            val fromPkg = packageDirOf(relPath)
            if (fromPkg == "ui" || fromPkg.startsWith("ui/")) continue
            val clean = stripCommentsAndStrings(file.readText())
            for (match in IMPORT_REGEX.findAll(clean)) {
                val (targetPkg, symbol) = splitTarget(match.groupValues[1], knownPackages)
                if (targetPkg == "." && (symbol == "R" || symbol == "BuildConfig")) continue
                if (targetPkg == fromPkg || targetPkg == "ui" || targetPkg.startsWith("ui/")) continue
                if (isDeclaredException(relPath, fromPkg, targetPkg, symbol)) continue
                graph.getOrPut(fromPkg) { HashSet() }.add(targetPkg)
            }
        }

        fun reachable(start: String): Set<String> {
            val visited = HashSet<String>()
            val queue = ArrayDeque<String>()
            queue.add(start)
            while (queue.isNotEmpty()) {
                for (next in graph[queue.removeFirst()].orEmpty()) {
                    if (visited.add(next)) queue.add(next)
                }
            }
            return visited
        }

        val reachMap = knownPackages
            .filterNot { it == "ui" || it.startsWith("ui/") }
            .associateWith { reachable(it) }
        val allowedCycle = setOf("notifications", "widget")
        val cycles = reachMap.keys
            .filter { p -> p in reachMap.getValue(p) }
            .map { p -> (setOf(p) + reachMap.getValue(p).filter { q -> p in reachMap[q].orEmpty() }).sorted() }
            .toSet()
            .filterNot { it.toSet() == allowedCycle }

        assertTrue(
            "Unexpected package cycles outside ui/:\n" + cycles.joinToString("\n") { it.joinToString(" <-> ") },
            cycles.isEmpty(),
        )
    }

    @Test
    fun `no new source file exceeds 1000 lines`() {
        val root = mainSourceRoot()
        val files = allMainKotlinFiles(root)
        assertTrue("Expected Kotlin sources under ${root.path}", files.isNotEmpty())

        val violations = mutableListOf<String>()
        for ((relPath, file) in files) {
            val lineCount = file.useLines { it.count() }
            if (lineCount > MAX_FILE_LINES && relPath !in LEGACY_FILES_OVER_1000_LINES) {
                violations.add("$relPath: $lineCount lines (max $MAX_FILE_LINES)")
            }
        }

        assertTrue(
            "New source files over $MAX_FILE_LINES lines are not allowed:\n" + violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }
}
