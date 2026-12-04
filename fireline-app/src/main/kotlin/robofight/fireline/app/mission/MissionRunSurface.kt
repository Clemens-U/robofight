package robofight.fireline.app.mission

import android.app.Activity
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import robofight.fireline.app.FirelineTheme
import robofight.fireline.app.view.EdgeWallGeometry
import robofight.fireline.app.view.FirelineGridView
import robofight.fireline.app.view.HeatBarView
import robofight.fireline.session.MissionSession
import robofight.fireline.session.RunSummary
import robofight.fireline.session.StepOutcome
import robofight.fireline.session.TelemetrySnapshot

/**
 * MISSION run surface (milestone 5; DESIGN-FIRELINE.md 5.2, PLAN 9.2/9.5):
 * mission header card, live grid with glyph legend, pinned firmware and
 * telemetry, the latest event (tap opens the full log as a
 * scrollable overlay, no separate tab), and the pinned RUN / STEP / RESET bar
 * at 48dp equal thirds (bar 52dp so each button keeps >= 48dp after the bar's
 * top padding - the milestone 7 accessibility measurement).
 *
 * Run control semantics (PLAN 9.5 gate items):
 *  - STEP is exactly one `MissionSession.step()` == one `FirelineWorld.tickOnce()`,
 *    including ticks in the middle of a multi-tick VM instruction;
 *  - RUN is a tick timer (Handler, ~3 ticks/s) that only calls `step()`; when
 *    the world finishes it stops itself and hands the RunSummary upward;
 *  - RESET rebuilds a fresh world from the same mission tuple (no hidden state).
 * Nothing animates except the permitted tick pacing: glyph state is whatever
 * the current tick computed (DESIGN 7).
 */
class MissionRunSurface(
    private val activity: Activity,
    private val theme: FirelineTheme,
    private val session: MissionSession,
    private val onRunFinished: (RunSummary) -> Unit,
    private val onMissionList: () -> Unit,
) {
    private val mission = session.mission
    private val sourceLines = session.firmwareSource.lines()

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val gridView = FirelineGridView(activity, theme).apply {
        contentDescription = "MISSION GRID"
    }
    private val heatBar = HeatBarView(activity, theme)

    private val tickLine = text(14, theme.text, face = theme.workFace)
    private val statusLine = text(14, theme.textDim, face = theme.workFace)
    private val vmFooter = text(9, theme.text, face = theme.workFace)
    private val monitorHeading = text(11, theme.textBright, face = theme.workFace)
    private val monitorSource = text(11, theme.textDim, face = theme.workFace).apply {
        setHorizontallyScrolling(true)
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) renderMonitorSource(session.telemetry())
        }
    }
    private val telemetryLabels = LinkedHashMap<String, TextView>()
    private val eventPreview = text(12, theme.text, face = theme.workFace).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val logColumn = column(matchParent, wrapContent)
    private val logOverlay = ScrollView(activity)

    private var latestEvent: String? = null

    val root: View

    init {
        val container = FrameLayout(activity)
        val main = column(matchParent, matchParent)
        container.addView(main)

        val card = column(matchParent, wrapContent).apply {
            background = theme.panelDrawable()
            setPadding(theme.dp(8), theme.dp(8), theme.dp(8), theme.dp(8))
        }
        card.addView(text(
            10, theme.textBright,
            "MISSION %02d / %s".format(mission.id, mission.name),
            theme.displayFace,
        ))
        val firmwareRow = row(matchParent, wrapContent)
        firmwareRow.addView(text(12, theme.text, session.firmwareName, theme.workFace),
            LinearLayout.LayoutParams(0, wrapContent, 1f))
        val details = column(matchParent, wrapContent).apply {
            setPadding(theme.dp(12), theme.dp(8), theme.dp(12), theme.dp(8))
        }
        details.addView(text(
            12, theme.text,
            "${MissionPickerModel.seedLabel(mission)}\nWIND ${MissionPickerModel.windLabel(mission)}  |  WATER ${mission.startingWater}  |  ${MissionPickerModel.timeLimitLabel(mission)}",
            theme.workFace,
        ))
        details.addView(text(12, theme.text,
            "NOZZLE RANGE ${robofight.fireline.WATER_RANGE} CELLS", theme.workFace))
        details.addView(text(14, theme.textBright, mission.briefing, theme.workFace).apply {
            layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent).apply {
                topMargin = theme.dp(8)
                bottomMargin = theme.dp(8)
            }
        })
        firmwareRow.addView(text(12, theme.exit, "BRIEFING +", theme.workFace).apply {
            setPadding(theme.dp(8), theme.dp(4), 0, theme.dp(4))
            contentDescription = "Show mission briefing and objectives"
            setOnClickListener {
                (details.parent as? ViewGroup)?.removeView(details)
                android.app.AlertDialog.Builder(activity)
                    .setTitle("MISSION %02d / %s".format(mission.id, mission.name))
                    .setView(ScrollView(activity).apply { addView(details) })
                    .setPositiveButton("CLOSE", null)
                    .show()
            }
        })
        firmwareRow.addView(text(12, theme.exit, "LIST", theme.workFace).apply {
            setPadding(theme.dp(8), theme.dp(4), 0, theme.dp(4))
            contentDescription = "Choose another mission"
            setOnClickListener { onMissionList() }
        })
        card.addView(firmwareRow)
        card.addView(chipRow(MissionPickerModel.objectiveChips(mission)))
        main.addView(card)
        val runStatus = row(matchParent, wrapContent).apply {
            setBackgroundColor(theme.panel)
            setPadding(theme.dp(8), theme.dp(4), theme.dp(8), theme.dp(4))
            layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent).apply {
                topMargin = theme.dp(6)
            }
        }
        runStatus.addView(tickLine, LinearLayout.LayoutParams(0, wrapContent, 1f))
        runStatus.addView(statusLine)

        main.addView(gridPanel(), LinearLayout.LayoutParams(matchParent, 0, 1f).apply {
            topMargin = theme.chromeBlockGapPx()
        })
        main.addView(instrumentRow(), LinearLayout.LayoutParams(matchParent, wrapContent).apply {
            topMargin = theme.chromeBlockGapPx()
        })
        main.addView(eventPanel())

        main.addView(controlBar())
        main.addView(runStatus)

        buildLogOverlay()
        container.addView(logOverlay)

        root = container
        refresh()
    }

    private fun gridPanel(): View = column(matchParent, wrapContent).apply {
        background = theme.panelDrawable()
        val padding = theme.dp(4)
        setPadding(padding, padding, padding, padding)
        addView(FrameLayout(activity).apply {
            addView(gridView, FrameLayout.LayoutParams(matchParent, matchParent, Gravity.CENTER))
        }, LinearLayout.LayoutParams(matchParent, 0, 1f))
        addView(text(LEGEND_SP, theme.text, face = theme.workFace).apply {
            text = coloredGlyphLegend()
        })
        addView(thinWallLegendRow())
    }

    private fun coloredGlyphLegend(): CharSequence {
        val colors = mapOf(
            '1' to theme.fire1,
            '4' to theme.fire4,
            'R' to theme.rover,
            '*' to theme.water,
            'C' to theme.civilian,
            'E' to theme.exit,
            'W' to theme.refill,
            'F' to theme.fuel,
            'P' to theme.asset,
            '#' to theme.wall,
            '.' to theme.empty,
        )
        val legend = SpannableStringBuilder()
        for (entry in GridLegend.GLYPHS.split("   ")) {
            if (legend.isNotEmpty()) legend.append("   ")
            val start = legend.length
            // Keep each symbol with its label when the legend wraps.
            legend.append(entry.replace(' ', '\u00a0'))
            for ((offset, glyph) in entry.substringBefore(' ').withIndex()) {
                val color = colors[glyph] ?: continue
                legend.setSpan(ForegroundColorSpan(color), start + offset, start + offset + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return legend
    }

    /** Stops the RUN timer; MainActivity calls it whenever the surface leaves. */
    fun stopRun() {
        running = false
        handler.removeCallbacks(ticker)
        refresh()
    }

    // ---- run control -------------------------------------------------------------

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            stepOnce()
            if (running) handler.postDelayed(this, MissionSession.RUN_TICK_MS)
        }
    }

    private fun stepOnce() {
        when (session.step()) {
            StepOutcome.ADVANCED -> {
                tailCurrentTick()
                refresh()
            }
            StepOutcome.FINISHED -> {
                tailCurrentTick()
                running = false
                handler.removeCallbacks(ticker)
                refresh()
                onRunFinished(session.summary())
            }
            StepOutcome.GUARD_STOPPED -> {
                running = false
                handler.removeCallbacks(ticker)
                statusLine.text = "TICK GUARD ${mission.maxTicks} REACHED  //  RESET or EDIT FIRMWARE"
                refresh()
            }
            StepOutcome.ALREADY_FINISHED -> refresh()
        }
    }

    /**
     * Keep the latest event visible across quiet ticks. The session owns the
     * complete history shown in the full log.
     */
    private fun tailCurrentTick() {
        val w = session.currentWorld
        w.lastEvents.lastOrNull()?.let { latestEvent = "%03d %s".format(w.tick, it) }
    }

    private fun controlBar(): View {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(matchParent, theme.dp(CONTROL_BAR_DP))
            setPadding(0, theme.dp(4), 0, 0)
        }
        bar.addView(controlButton("RUN", theme.runFill, theme.runText) {
            if (session.finished || running) return@controlButton
            running = true
            ticker.run()
        })
        bar.addView(View(activity), LinearLayout.LayoutParams(theme.dp(6), 1))
        bar.addView(controlButton("STEP", theme.secondaryFill, theme.secondaryText) {
            if (session.finished) return@controlButton
            if (running) {
                // First press interrupts RUN at the current tick; subsequent
                // presses advance one tick, including pending multi-tick ops.
                stopRun()
                refresh()
            } else stepOnce()
        })
        bar.addView(View(activity), LinearLayout.LayoutParams(theme.dp(6), 1))
        bar.addView(controlButton("RESET", theme.secondaryFill, theme.secondaryText) {
            stopRun()
            session.reset()
            latestEvent = null
            refresh()
        })
        return bar
    }

    private fun controlButton(label: String, fill: Int, textColor: Int, onClick: () -> Unit): TextView =
        text(8, textColor, label, theme.displayFace).apply {
            background = theme.panelDrawable(fill = fill, stroke = fill)
            gravity = Gravity.CENTER
            contentDescription = label
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, matchParent, 1f)
        }

    // ---- instrument row ----------------------------------------------------------

    /**
     * One framed panel around both instrument columns (milestone 9): a single
     * `panelDrawable` border encloses the RF-8 column and the TELEMETRY column,
     * separated by a 1dp vertical rule in the border token color. The row is a
     * horizontal LinearLayout, so the panel stretches to the taller column.
     * Both columns start at the top so their headings share a baseline.
     * The columns carry no frames of their own (the old
     * double-border look came from each column having its own panelDrawable).
     */
    private fun instrumentRow(): View {
        val panel = row(matchParent, wrapContent).apply { background = theme.panelDrawable() }

        val vm = column(matchParent, matchParent).apply {
            setPadding(theme.dp(8), theme.dp(5), theme.dp(7), theme.dp(5))
        }
        val heading = row(matchParent, wrapContent)
        heading.addView(monitorHeading, LinearLayout.LayoutParams(0, wrapContent, 1f))
        heading.addView(text(10, theme.exit, "INSPECT", theme.workFace))
        vm.addView(heading)
        vm.addView(monitorSource, LinearLayout.LayoutParams(matchParent, 0, 1f))
        vm.addView(vmFooter, LinearLayout.LayoutParams(matchParent, wrapContent))

        val separator = View(activity).apply {
            setBackgroundColor(theme.border)
            layoutParams = LinearLayout.LayoutParams(theme.dp(1), matchParent)
        }

        val tele = column(0, wrapContent).apply {
            setPadding(theme.dp(7), theme.dp(5), theme.dp(8), theme.dp(5))
            layoutParams = LinearLayout.LayoutParams(0, wrapContent, 1f)
        }
        tele.addView(text(11, theme.textBright, "TELEMETRY", theme.workFace))
        for (name in TELEMETRY_ORDER) {
            val label = text(10, theme.text, "$name --", theme.workFace)
            telemetryLabels[name] = label
            tele.addView(label)
        }
        heatBar.layoutParams = LinearLayout.LayoutParams(matchParent, theme.dp(HEAT_BAR_DP)).apply {
            topMargin = theme.dp(2)
            bottomMargin = theme.dp(2)
        }
        tele.addView(heatBar)

        // Telemetry sets the panel height. The firmware viewport shares that
        // height and uses the space between its heading and footer.
        panel.addView(FrameLayout(activity).apply {
            addView(vm, FrameLayout.LayoutParams(matchParent, matchParent))
        }, LinearLayout.LayoutParams(0, matchParent, 1.65f))
        panel.addView(separator)
        panel.addView(tele)
        val inspect = { showInstrumentDetails() }
        panel.setOnClickListener { inspect() }
        vm.setOnClickListener { inspect() }
        tele.setOnClickListener { inspect() }
        return panel
    }

    /** A readable paused snapshot; closing never silently resumes execution. */
    private fun showInstrumentDetails() {
        stopRun()
        val telemetry = session.telemetry()
        val body = column(matchParent, wrapContent).apply {
            setPadding(theme.dp(12), theme.dp(8), theme.dp(12), theme.dp(8))
        }
        val lines = listOf("RF-8", vmFooter.text, telemetry.instructionText) +
            telemetry.contextLines.map { (line, source) ->
                val marker = if (line == telemetry.instructionLine) ">" else " "
                "%s %04d  %s".format(marker, line, source)
            } + listOf("", "TELEMETRY") + telemetryLabels.values.map { it.text } +
            "HEAT OVERLOAD > ${MissionSession.HEAT_THRESHOLD}"
        lines.forEach { line ->
            body.addView(text(14, theme.text, line.toString(), theme.workFace).apply {
                layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent)
            })
        }
        android.app.AlertDialog.Builder(activity)
            .setTitle("INSPECT  /  TICK ${session.tick}  /  PAUSED")
            .setView(ScrollView(activity).apply { addView(body) })
            .setPositiveButton("CLOSE", null)
            .show()
    }

    private fun eventPanel(): View {
        val panel = column(matchParent, wrapContent).apply {
            background = theme.panelDrawable()
            setPadding(theme.dp(8), theme.dp(4), theme.dp(8), theme.dp(4))
            minimumHeight = theme.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent).apply {
                topMargin = theme.chromeBlockGapPx()
            }
            isFocusable = true
            setOnClickListener { showLogOverlay() }
        }
        panel.addView(text(12, theme.textBright, "EVENTS  /  tap for full log", theme.workFace))
        panel.addView(eventPreview, LinearLayout.LayoutParams(matchParent, wrapContent))
        return panel
    }

    // ---- full-log overlay (DESIGN 5.2: tap the event panel, no separate tab) ----

    private fun buildLogOverlay() {
        logOverlay.visibility = View.GONE
        logOverlay.setBackgroundColor(theme.field)
        logOverlay.isVerticalScrollBarEnabled = true
        val body = column(matchParent, wrapContent).apply {
            setPadding(theme.dp(10), theme.dp(10), theme.dp(10), theme.dp(10))
        }
        val head = row(matchParent, wrapContent)
        head.addView(text(14, theme.textBright, "EVENT LOG / newest first", theme.workFace),
            LinearLayout.LayoutParams(0, wrapContent, 1f))
        head.addView(spacer())
        head.addView(button("CLOSE", theme.secondaryFill, theme.secondaryText) {
            logOverlay.visibility = View.GONE
        })
        body.addView(head)
        logColumn.layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent)
        body.addView(logColumn)
        logOverlay.addView(body)
    }

    private fun showLogOverlay() {
        stopRun()
        refresh()
        logColumn.removeAllViews()
        val lines = session.fullLogNewestFirst()
        if (lines.isEmpty()) logColumn.addView(text(14, theme.textDim, "no events yet", theme.workFace))
        for (line in lines) {
            logColumn.addView(text(14, theme.text, line, theme.workFace).apply {
                layoutParams = LinearLayout.LayoutParams(matchParent, wrapContent).apply {
                    topMargin = theme.dp(4)
                }
            })
        }
        logOverlay.visibility = View.VISIBLE
        logOverlay.scrollTo(0, 0)
    }

    // ---- refresh ------------------------------------------------------------------

    /**
     * How many thin wall segments the grid draws for the current world. Same
     * mapping the view strokes with, so the accessibility line never disagrees
     * with the canvas (step E3).
     */
    private fun thinWallCount(): Int = EdgeWallGeometry.segmentsOf(
        session.currentWorld.wallVertRowMajor(),
        session.currentWorld.wallHorizRowMajor(),
    ).size

    private fun refresh() {
        val t = session.telemetry()
        val statusLabel = statusText(
            status = session.status,
            failureReason = session.failureReason,
            guardReached = session.guardReached,
            running = running,
        )
        gridView.world = session.currentWorld
        // Accessibility: the canvas grid carries a concise per-refresh state
        // line so the run surface is usable with touch explored off (9.5 gate).
        gridView.contentDescription = gridContentDescription(
            missionId = mission.id,
            statusLabel = statusLabel,
            telemetry = t,
            thinWalls = thinWallCount(),
        )
        tickLine.text = "TICK ${t.tick} / ${t.timeLimit}"
        tickLine.contentDescription = tickLine.text
        statusLine.text = statusLabel
        statusLine.contentDescription = statusLabel
        statusLine.setTextColor(
            if (session.status != null) theme.textBright else theme.textDim,
        )

        val flags = listOf(flag(t.flagC, "C"), flag(t.flagZ, "Z"), flag(t.flagN, "N"), flag(t.flagV, "V"))
        vmFooter.text = "A ${t.a}  X ${t.x}  Y ${t.y}\nSP ${t.spHex}  PC ${t.pcHex}  FLAGS ${flags.joinToString(" ")}"
        monitorHeading.text = when {
            t.instructionLine <= 0 -> "RF-8"
            t.executing -> "RF-8 / EXECUTING"
            else -> "RF-8 / NEXT"
        }
        renderMonitorSource(t)
        telemetryLabels.getValue("FIRE_DIST").text = "FIRE_DIST  ${t.fireDist}"
        telemetryLabels.getValue("FIRE_LEVEL").text = "FIRE_LEVEL  ${t.fireLevel}"
        telemetryLabels.getValue("CIV_COUNT").text = "CIV_COUNT  ${t.civCount}"
        telemetryLabels.getValue("WATER").text = "WATER  ${t.water} / ${MissionSession.WATER_LIMIT}"
        telemetryLabels.getValue("HP").text = "HP  ${t.hp} / ${MissionSession.HP_LIMIT}"
        telemetryLabels.getValue("HEAT").text = "HEAT  ${t.heat} / ${MissionSession.HEAT_LIMIT}"
        telemetryLabels.getValue("SHIELD").text = "SHIELD  ${t.shieldTicks}"
        telemetryLabels.getValue("WIND").text = "WIND  ${t.windLabel}"
        telemetryLabels.getValue("MISSION").text = "MISSION  ${t.missionBitsHex}"
        heatBar.value = t.heat
        heatBar.max = MissionSession.HEAT_LIMIT
        heatBar.threshold = MissionSession.HEAT_THRESHOLD

        eventPreview.text = latestEvent ?: "No events yet"
    }

    private fun renderMonitorSource(t: TelemetrySnapshot) {
        if (t.instructionLine <= 0) {
            monitorSource.text = t.instructionText
            return
        }
        val visibleLines = (monitorSource.height / monitorSource.lineHeight.coerceAtLeast(1)).coerceAtLeast(1)
        val active = t.instructionLine - 1
        val start = (active - visibleLines / 3).coerceIn(0, (sourceLines.size - visibleLines).coerceAtLeast(0))
        val text = SpannableStringBuilder()
        for (index in start until minOf(start + visibleLines, sourceLines.size)) {
            if (text.isNotEmpty()) text.append('\n')
            val lineStart = text.length
            val selected = index == active
            text.append("%s %04d  %s".format(if (selected) ">" else " ", index + 1, sourceLines[index]))
            if (selected) {
                text.setSpan(ForegroundColorSpan(theme.textBright), lineStart, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(BackgroundColorSpan(theme.panel2), lineStart, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        monitorSource.text = text
    }

    private fun flag(on: Boolean, name: String): String = if (on) "$name!" else name.lowercase()

    // ---- view builders (house style) --------------------------------------------

    private fun button(label: String, fill: Int, textColor: Int, onClick: () -> Unit): TextView =
        text(8, textColor, label, theme.displayFace).apply {
            background = theme.panelDrawable(fill = fill, stroke = fill)
            setPadding(theme.dp(8), theme.dp(5), theme.dp(8), theme.dp(5))
            gravity = Gravity.CENTER
            contentDescription = label
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(wrapContent, wrapContent)
        }

    /**
     * Thin-wall legend entry (PLAN-EDGE-WALLS.md 5, DESIGN-FIRELINE.md
     * amendment A-6): a short thick segment in the wall token followed by the
     * wording, so the legend carries the same visual the grid draws - a line on
     * the border between two cells - and not a glyph. Always present; the entry
     * teaches the concept whether or not the current mission uses it (step E3).
     */
    private fun thinWallLegendRow(): View {
        val row = row(matchParent, wrapContent).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, theme.dp(3), 0, 0)
        }
        row.addView(View(activity).apply {
            setBackgroundColor(theme.wall)
            contentDescription = GridLegend.THIN_WALL_LABEL
            layoutParams = LinearLayout.LayoutParams(
                theme.dp(GridLegend.THIN_WALL_SWATCH_WIDTH_DP),
                theme.dp(GridLegend.THIN_WALL_SWATCH_HEIGHT_DP),
            )
        })
        row.addView(text(LEGEND_SP, theme.text, GridLegend.THIN_WALL_ENTRY, theme.workFace).apply {
            setPadding(theme.dp(4), 0, 0, 0)
        })
        return row
    }

    private fun chipRow(chips: List<String>): View {
        val row = row(matchParent, wrapContent).apply { setPadding(0, theme.dp(4), 0, theme.dp(4)) }
        for (chip in chips) {
            row.addView(text(12, theme.text, chip.replace('_', ' '), theme.workFace).apply {
                background = theme.panelDrawable(fill = theme.panel2, stroke = theme.border)
                setPadding(theme.dp(4), theme.dp(2), theme.dp(4), theme.dp(2))
                contentDescription = chip
            })
        }
        return row
    }

    private fun text(sizeSp: Int, color: Int, value: String = "", face: Typeface = theme.displayFace): TextView =
        TextView(activity).apply {
            text = value
            setTextColor(color)
            typeface = face
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
            includeFontPadding = false
            // Natural monospace leading keeps larger text compact.
            setLineSpacing(0f, 1f)
            layoutParams = LinearLayout.LayoutParams(wrapContent, wrapContent)
        }

    private fun row(width: Int, height: Int) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = ViewGroup.LayoutParams(width, height)
    }

    private fun column(width: Int, height: Int) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(width, height)
    }

    private fun spacer(): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
    }

    companion object {
        private const val CONTROL_BAR_DP = 52
        private const val HEAT_BAR_DP = 10
        private const val LEGEND_SP = 10
        // Legend wording lives in GridLegend (step E3): the glyph line plus the
        // thin-wall entry, both assertable without an Activity.

        /**
         * The MISSION GRID accessibility line uses the same state as the status band.
         * The rover is `roverX` / `roverY` / `roverFacing` from the telemetry snapshot,
         * never the VM `x` / `y` registers (they only hold the rover coordinates
         * while a VM op runs, which is the defect commit 5edf5e3 found on
         * device), and the wall count is the number of segments
         * `EdgeWallGeometry` strokes for the same world (step E3). Pure, so a
         * unit test can pin it at a real tick rather than at tick 0.
         */
        fun gridContentDescription(
            missionId: Int,
            statusLabel: String,
            telemetry: TelemetrySnapshot,
            thinWalls: Int,
        ): String =
            "MISSION GRID " + statusLabel.lowercase() +
                " mission " + "%02d".format(missionId) +
                " tick " + telemetry.tick + " of " + telemetry.timeLimit +
                " rover at x " + telemetry.roverX + " y " + telemetry.roverY +
                " facing " + telemetry.roverFacing +
                " hp " + telemetry.hp + " heat " + telemetry.heat + " water " + telemetry.water +
                " fire distance " + telemetry.fireDist + " civilians " + telemetry.civCount +
                " thin walls " + thinWalls

        /** Status band under the control bar (released line): the tick is the sibling row's job. */
        fun statusText(
            status: robofight.fireline.RunStatus?,
            failureReason: robofight.fireline.FailureReason?,
            guardReached: Boolean,
            running: Boolean,
        ): String = when {
            status == robofight.fireline.RunStatus.SUCCESS -> "SUCCESS"
            failureReason != null -> "FAILURE"
            status == robofight.fireline.RunStatus.FAILURE -> "FAILURE"
            guardReached -> "TICK GUARD REACHED"
            else -> if (running) "RUNNING" else "PAUSED"
        }

        private val TELEMETRY_ORDER =
            listOf("FIRE_DIST", "FIRE_LEVEL", "CIV_COUNT", "WATER", "HP", "HEAT", "SHIELD", "WIND", "MISSION")
        private val matchParent = ViewGroup.LayoutParams.MATCH_PARENT
        private val wrapContent = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
