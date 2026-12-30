@file:OptIn(ExperimentalSharedTransitionApi::class)

package de.moritzbelli.gapmin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.Notice
import de.moritzbelli.gapmin.UiState
import de.moritzbelli.gapmin.core.DayLabel
import de.moritzbelli.gapmin.core.DaySeries
import de.moritzbelli.gapmin.core.ActivityType
import de.moritzbelli.gapmin.core.TrackSample
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** `compact` tabs show only their icon (data management is not a daily destination). */
enum class Tab(val label: String, val icon: ImageVector, val compact: Boolean = false) {
    TODAY("Heute", GIcons.Sun),
    RUNS("Aktivitäten", GIcons.Run),
    SLEEP("Schlaf", GIcons.Moon),
    TRENDS("Trends", GIcons.Trend),
    DATA("Daten", GIcons.Data, compact = true),
}

@Composable
fun GapminApp(
    state: UiState,
    actions: DataActions,
    loadTrack: (String, (List<TrackSample>) -> Unit) -> Unit,
    loadDay: (String, (DaySeries) -> Unit) -> Unit,
    dismissNotice: () -> Unit,
    initialTab: Tab? = null,
    initialRun: String? = null,
    initialLongevity: Boolean = false,
    onLabel: (String, DayLabel) -> Unit = { _, _ -> },
    onDecideSleep: (de.moritzbelli.gapmin.core.PossibleSleep, Int) -> Unit = { _, _ -> },
) {
    var tab by rememberSaveable { mutableStateOf(initialTab ?: Tab.TODAY) }
    var openLongevity by rememberSaveable { mutableStateOf(initialLongevity) }
    var openRun by rememberSaveable { mutableStateOf(initialRun) }
    var filter by rememberSaveable { mutableStateOf<ActivityType?>(null) }
    var sort by rememberSaveable { mutableStateOf(RunSort.DATE) }
    var night by rememberSaveable { mutableIntStateOf(0) }
    var runsMode by rememberSaveable { mutableStateOf(RunsMode.GALLERY) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var routedEmpty by rememberSaveable { mutableStateOf(false) }
    val todayList = rememberLazyListState()
    val runsList = rememberLazyListState()
    val sleepList = rememberLazyListState()
    val trendsList = rememberLazyListState()
    val dataList = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // first start without data: go straight to the import
    LaunchedEffect(state.loaded) {
        if (state.loaded && !routedEmpty && initialTab == null) {
            routedEmpty = true
            if (state.stats.activities == 0 && state.stats.nights == 0 && state.days.isEmpty()) tab = Tab.DATA
        }
    }
    LaunchedEffect(state.nights.size) { if (night >= state.nights.size) night = 0 }
    LaunchedEffect(state.days.size) { if (day >= state.days.size) day = 0 }

    val visible = remember(state.runs, filter, sort) { visibleRuns(state.runs, filter, sort) }

    BackHandler(openRun != null) { openRun = null }
    BackHandler(openRun == null && tab != Tab.TODAY) { tab = Tab.TODAY }
    BackHandler(openLongevity) { openLongevity = false }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPad = navInset + 104.dp

    val refresh = remember(state.busy, actions) { RefreshControl(state.busy, actions.refresh) }
    CompositionLocalProvider(LocalRefresh provides refresh) {
    Box(Modifier.fillMaxSize().background(G.bg)) {
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = openRun,
                transitionSpec = { fadeIn(tween(G.T_SLOW, easing = G.easeOut)) togetherWith fadeOut(tween(G.T_BASE)) },
                label = "detail",
            ) { runId ->
                val shared = SharedRoute(this@SharedTransitionLayout, this@AnimatedContent)
                if (runId != null && visible.any { it.id == runId }) {
                    RunDetailPager(
                        runs = visible,
                        initialId = runId,
                        shared = shared,
                        hr = state.insights.training?.hr,
                        loadTrack = loadTrack,
                        onPageRun = { },
                        onClose = { openRun = null },
                        dataVersion = state.dataVersion,
                    )
                } else {
                    Box(Modifier.fillMaxSize()) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                (fadeIn(tween(G.T_BASE, delayMillis = 60)) + slideInVertically(tween(G.T_SLOW, easing = G.easeOut)) { it / 40 }) togetherWith
                                    fadeOut(tween(G.T_FAST))
                            },
                            label = "tab",
                        ) { t ->
                            when (t) {
                                Tab.TODAY -> TodayScreen(
                                    state.days, state.nights, state.runs, state.insights, day, { day = it }, loadDay, todayList, bottomPad,
                                    onOpenSleep = { tab = Tab.SLEEP },
                                    // the run may be hidden by an active filter on the runs tab, so show everything
                                    onOpenRun = { filter = null; openRun = it.id },
                                    onOpenTraining = { runsMode = RunsMode.ANALYSIS; tab = Tab.RUNS },
                                    onOpenTrends = { tab = Tab.TRENDS },
                                    onGoToData = { tab = Tab.DATA },
                                    dataVersion = state.dataVersion,
                                    onOpenLongevity = { openLongevity = true },
                                    label = state.days.getOrNull(day)?.date?.let { state.labels[it] } ?: DayLabel(),
                                    onLabel = onLabel,
                                )
                                Tab.RUNS -> RunsScreen(
                                    state.runs, visible, filter, sort, runsMode, state.insights, runsList, bottomPad, shared,
                                    onMode = { runsMode = it },
                                    onFilter = { filter = it },
                                    onSort = { sort = it },
                                    onOpen = { openRun = it.id },
                                    onGoToData = { tab = Tab.DATA },
                                )
                                Tab.SLEEP -> SleepScreen(state.nights, state.insights, night, { night = it }, sleepList, bottomPad, onGoToData = { tab = Tab.DATA }, sleepGoalMin = state.profile.sleepGoalMin, naps = state.naps, possibleSleep = state.possibleSleep, onDecideSleep = onDecideSleep)
                                Tab.TRENDS -> TrendsScreen(state.days, state.insights, trendsList, bottomPad, onGoToData = { tab = Tab.DATA })
                                Tab.DATA -> DataScreen(state, actions, dataList, bottomPad)
                            }
                        }
                        // status bar scrim so scrolled content does not collide with the clock
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                                .background(G.bg),
                        )
                        NavPill(
                            tab,
                            onSelect = { t ->
                                if (t == tab) {
                                    // tapping the active tab scrolls to the top, like native apps
                                    scope.launch {
                                        when (t) {
                                            Tab.TODAY -> todayList.animateScrollToItem(0)
                                            Tab.RUNS -> runsList.animateScrollToItem(0)
                                            Tab.SLEEP -> sleepList.animateScrollToItem(0)
                                            Tab.TRENDS -> trendsList.animateScrollToItem(0)
                                            Tab.DATA -> dataList.animateScrollToItem(0)
                                        }
                                    }
                                } else {
                                    tab = t
                                }
                            },
                            busy = state.busy != null,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                        // longevity index details above the tabs
                        AnimatedVisibility(
                            openLongevity,
                            enter = fadeIn(tween(G.T_BASE)) + slideInVertically(tween(G.T_SLOW, easing = G.easeOut)) { it / 12 },
                            exit = fadeOut(tween(G.T_FAST)) + slideOutVertically(tween(G.T_BASE)) { it / 16 },
                        ) {
                            LongevityScreen(
                                state.insights.longevity,
                                onClose = { openLongevity = false },
                                onGoToData = { openLongevity = false; tab = Tab.DATA },
                            )
                        }
                    }
                }
            }
        }
        // progress is shown by the refresh button in the header; the banner only reports the result
        NoticeBanner(state.notice, null, dismissNotice, Modifier.align(Alignment.TopCenter))
    }
    }
}

/**
 * Floating navigation: icons only, the active tab grows to show its name. Width and colours animate with a soft spring.
 */
@Composable
private fun NavPill(tab: Tab, onSelect: (Tab) -> Unit, busy: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(G.bg.copy(alpha = 0f), G.bg.copy(alpha = 0.9f), G.bg)))
            .navigationBarsPadding()
            .padding(top = G.s6, bottom = G.s3),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(G.surfaceSolid.copy(alpha = 0.96f))
                .border(1.dp, G.hairline, CircleShape)
                .padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
        ) {
            for (t in Tab.entries) {
                val on = t == tab
                val bg by animateColorAsState(if (on) G.surface3 else Color.Transparent, tween(G.T_BASE), label = "navBg")
                val tint by animateColorAsState(if (on) G.accent else G.text3, tween(G.T_BASE), label = "navTint")
                Row(
                    Modifier
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .pressable({ onSelect(t) }, haptic = true)
                        .animateContentSize(spring(dampingRatio = 0.78f, stiffness = 520f))
                        .padding(horizontal = if (t.compact) 13.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, t.label, tint = tint, modifier = Modifier.size(if (t.compact) 17.dp else 18.dp))
                    if (on && !t.compact) {
                        Spacer(Modifier.width(8.dp))
                        Text(t.label, style = T.sm.copy(fontWeight = FontWeight.Medium), color = G.text1, maxLines = 1, softWrap = false)
                    }
                    if (t == Tab.DATA && busy) {
                        Spacer(Modifier.width(4.dp))
                        Dot(G.accent, 5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(notice: Notice?, busyStep: String?, onDismiss: () -> Unit, modifier: Modifier) {
    var shown by remember { mutableStateOf<Notice?>(null) }
    LaunchedEffect(notice) {
        shown = notice
        if (notice != null) {
            delay(if (notice.ok) 3500 else 6000)
            if (shown == notice) shown = null
        }
    }
    val text = busyStep?.let { "$it …" } ?: shown?.text
    val ok = busyStep != null || shown?.ok != false
    AnimatedVisibility(
        text != null,
        modifier = modifier.statusBarsPadding().padding(G.s3),
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(G.rMd))
                .background(G.surfaceSolid)
                .border(1.dp, if (ok) G.hairlineStrong else G.bad.copy(alpha = 0.5f), RoundedCornerShape(G.rMd))
                .pressable({ shown = null; onDismiss() })
                .padding(horizontal = G.s4, vertical = G.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(if (busyStep != null) G.accent else if (ok) G.good else G.bad)
            Spacer(Modifier.width(G.s3))
            Text(text ?: "", style = T.sm, color = G.text1)
        }
    }
}
