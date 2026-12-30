package de.moritzbelli.gapmin.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.moritzbelli.gapmin.UiState
import de.moritzbelli.gapmin.core.GadgetbridgeImport
import de.moritzbelli.gapmin.core.Health
import de.moritzbelli.gapmin.core.Insights
import de.moritzbelli.gapmin.core.RunAnalysis
import de.moritzbelli.gapmin.core.JdbcSql
import de.moritzbelli.gapmin.core.Repo
import de.moritzbelli.gapmin.core.Schema
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the main screens with the demo export on a phone-sized screen and writes PNGs to
 * build/screenshots (CI publishes them). Run: ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: de.moritzbelli.gapmin.core.Sql

    private val state: UiState by lazy {
        val demo = listOf("../../web/public/demo/gadgetbridge-demo.zip", "../web/public/demo/gadgetbridge-demo.zip").map(::File).first { it.exists() }
        db = JdbcSql.open(null)
        Schema.migrate(db)
        GadgetbridgeImport(db, { JdbcSql.open(it, readOnly = true) }, File(System.getProperty("java.io.tmpdir"), "gapmin-shot")).run(demo)
        RunAnalysis.update(db)
        // the demo user has no birthday; set one so the fitness part of the longevity index shows
        Repo.setProfile(db, 1990, true)
        val nights = Repo.listNights(db)
        val days = Health.listDays(db, 100_000)
        val runs = Repo.listRuns(db)
        // the demo ends on a fixed date: evaluate training load as of the last run, not as of the build day
        val last = java.time.Instant.ofEpochSecond(runs.maxOf { it.startTs }).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        UiState(
            loaded = true, runs = runs, nights = nights, days = days, stats = Repo.stats(db),
            insights = Insights.compute(db, days, nights, last),
            watch = Repo.watch(db, 100_000), profile = Repo.profile(db),
        )
    }

    private val actions = DataActions({}, {}, {}, {}, { _, _, _ -> }, {}, {})

    private fun shot(name: String, tab: Tab, run: String? = null) = render(name) {
        GapminApp(state, actions, { _, cb -> cb(emptyList()) }, { d, cb -> cb(Health.daySeries(db, d)) }, {}, initialTab = tab, initialRun = run)
    }

    private fun render(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { GapminTheme { content() } }
        compose.mainClock.advanceTimeBy(3000)
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun today() = shot("0-heute", Tab.TODAY)
    @Test fun runs() = shot("1-laeufe", Tab.RUNS)
    @Test fun detail() = shot("2-lauf-detail", Tab.RUNS, state.runs.first().id)
    @Test fun sleep() = shot("3-schlaf", Tab.SLEEP)
    @Test fun trends() = shot("4-trends", Tab.TRENDS)
    @Test fun trendsSleep() = render("6-trends-schlaf") {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(G.bg).padding(16.dp),
        ) { SleepTrends(state.nights, 0) }
    }
    @Test fun trendsHealth() = render("7-trends-health") {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(G.bg).padding(16.dp),
        ) { HealthTrends(state.days, 0) }
    }
    @Test fun data() = shot("5-daten", Tab.DATA)
    @Test fun analysis() = render("8-laeufe-analyse") {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(G.bg).padding(16.dp),
        ) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                TrainingAnalysis(state.insights.training, state.insights.garmin, rememberReveal()) {}
            }
        }
    }
    @Test fun todayLower() = render("9-heute-kennzahlen") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 4)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg)) {
            TodayScreen(
                state.days, state.nights, state.runs, state.insights, 0, {}, { d, cb -> cb(Health.daySeries(db, d)) }, list, 120.dp,
                {}, {}, {}, {}, {},
            )
        }
    }
    @Test fun todayActivity() = render("11-heute-aktivitaet") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 5, initialFirstVisibleItemScrollOffset = 2700)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg)) {
            TodayScreen(
                state.days, state.nights, state.runs, state.insights, 0, {}, { d, cb -> cb(Health.daySeries(db, d)) }, list, 120.dp,
                {}, {}, {}, {}, {},
            )
        }
    }
    @Test fun dataWatch() = render("12-daten-uhr") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 3)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg)) {
            DataScreen(state, actions, list, 120.dp)
        }
    }
    @Test fun sleepGarmin() = render("13-schlaf-garmin") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 8, initialFirstVisibleItemScrollOffset = 4000)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg)) {
            SleepScreen(state.nights, state.insights, 0, {}, list, 120.dp, {}, sleepGoalMin = state.profile.sleepGoalMin)
        }
    }
    @Test fun sleepPossible() = render("14-schlaf-moeglich") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 3)
        val n = state.nights.first()
        val open = de.moritzbelli.gapmin.core.PossibleSleep("demo", n.wakeTs + 7 * 3600, n.wakeTs + 7 * 3600 + 2700, 0, 51.0, 55.0, 14.0)
        val confirmed = open.copy(startTs = n.bedTs - 3 * 3600, endTs = n.bedTs - 7000, status = 1)
        val nap = de.moritzbelli.gapmin.core.SleepNap(
            "nap", n.night, n.wakeTs + 30000, n.wakeTs + 30000, n.wakeTs + 32400, n.wakeTs + 32400, 40.0, 40.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0,
            52.0, null, null, listOf(de.moritzbelli.gapmin.core.HypnoSeg(0, 40, 5)), "watch",
            listOf(de.moritzbelli.gapmin.core.HypnoSeg(0, 9, 2), de.moritzbelli.gapmin.core.HypnoSeg(9, 21, 3), de.moritzbelli.gapmin.core.HypnoSeg(30, 10, 2)),
            de.moritzbelli.gapmin.core.StageEstimate.Fit(20, 55, 50),
        )
        // the last night with a first half without stages, 60 min awake in between
        val split = n.copy(
            bedTs = n.bedTs - 2 * 3600,
            hypnogram = listOf(de.moritzbelli.gapmin.core.HypnoSeg(0, 60, 5), de.moritzbelli.gapmin.core.HypnoSeg(60, 60, 1)) +
                n.hypnogram.map { it.copy(offsetMin = it.offsetMin + 120) },
        )
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg)) {
            SleepScreen(listOf(split) + state.nights.drop(1), state.insights, 0, {}, list, 120.dp, {}, naps = listOf(nap), possibleSleep = listOf(confirmed, open))
        }
    }
    @Test fun longevity() = render("15-langlebigkeit") {
        LongevityScreen(state.insights.longevity, {}, {})
    }
    @Test fun longevityDerivation() = render("16-langlebigkeit-herleitung") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 3)
        LongevityScreen(state.insights.longevity, {}, {}, list)
    }
    @Test fun longevityExtras() = render("17-langlebigkeit-kennzahlen") {
        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 4, initialFirstVisibleItemScrollOffset = 1400)
        LongevityScreen(state.insights.longevity, {}, {}, list)
    }
    @Test fun runDetailLower() = render("10-lauf-analyse") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg).padding(16.dp)) {
            RunAnalysisCard(state.runs[1], state.insights.training?.hr)
        }
    }
    @Test fun runRouteView() = render("14-lauf-strecke") {
        val run = state.runs.first { r -> Repo.track(db, r.id).count { it.lat != null } > 50 }
        val series = TrackSeries.from(Repo.track(db, run.id))!!
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(G.bg).padding(16.dp)) {
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                Segmented(TrackView.entries.map { it to it.label }, TrackView.ROUTE, {}, androidx.compose.ui.Modifier.fillMaxWidth())
                RouteHeatCard("Pace", "min/km", series, series.pace, INTENSITY, 1.4f, invert = true) { de.moritzbelli.gapmin.core.Fmt.pace(it) }
                RouteHeatCard("Herzfrequenz", "bpm", series, series.hr, INTENSITY, 1.4f) { it.toInt().toString() }
            }
        }
    }
}
