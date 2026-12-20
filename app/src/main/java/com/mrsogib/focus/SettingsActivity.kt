package com.mrsogib.focus

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Session screen settings:
 *  - how apps are labelled (icon only / name only / both)
 *  - Block mode (with "Display over other apps") and strict mode (screen pinning, no apps)
 *  - the 10 app slots of the focus screen: add, replace, rename, remove by hand
 */
class SettingsActivity : Activity() {

    private class AppItem(val pkg: String, val label: String, val icon: Drawable)

    companion object {
        private const val PER_ROW = 5
    }

    private lateinit var blockStatus: TextView
    private lateinit var overlayStatus: TextView
    private lateinit var overlayBtn: Button
    private lateinit var grid: LinearLayout
    private lateinit var hint: TextView
    private lateinit var actions: LinearLayout
    private lateinit var actionName: TextView

    private val slots = mutableListOf<String>()   // 10 entries, "" = empty slot
    private var selected = -1                      // slot whose Replace / Rename / Remove show
    private var apps: List<AppItem> = emptyList() // all launchable apps, filled in the background

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        slots.addAll(Prefs.slots(this))

        val pad = Ui.dp(this, 20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(Ui.text(this, "Session screen", 22f, Ui.TEXT))

        root.addView(Ui.text(this, "App labels", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 20), 0, 0)
        })
        val group = RadioGroup(this)
        val names = listOf("Icon only", "Name only", "Icon and name")
        names.forEachIndexed { i, n ->
            group.addView(RadioButton(this).apply {
                id = 100 + i
                text = n
                setTextColor(Ui.TEXT)
            })
        }
        group.check(100 + Prefs.appMode(this))
        group.setOnCheckedChangeListener { _, id -> Prefs.setAppMode(this, id - 100) }
        root.addView(group)

        // Block mode: the way to allow ONLY the chosen apps.
        root.addView(optionSwitch("Block other apps during focus", Prefs.block(this)) { b ->
            Prefs.setBlock(this, b)
            if (b && !BlockService.isEnabled(this)) askAccessibility()
        })
        blockStatus = Ui.text(this, "", 12f, Ui.MUTED)
        root.addView(blockStatus)

        // CHANGED (what): a "Display over other apps" status line and an Allow button.
        // (how) the button opens Android's page for this permission; the line and button
        // update when the user comes back (onResume). Block mode works without it, but then
        // the plate only appears after Android reports the change.
        // (why) with the permission the plate covers Home and Recents before they show.
        overlayStatus = Ui.text(this, "", 12f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 8), 0, 0)
        }
        root.addView(overlayStatus)
        overlayBtn = Ui.button(this, "Allow display over other apps", Ui.BTN2, Ui.TEXT) { openOverlaySettings() }
        root.addView(overlayBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)).apply { topMargin = Ui.dp(this@SettingsActivity, 8) })

        root.addView(optionSwitch("Strict mode (pin this screen, no apps at all)", Prefs.strict(this)) { b ->
            Prefs.setStrict(this, b)
        })
        root.addView(Ui.text(this,
            "Android asks you to confirm screen pinning. While pinned, other apps cannot open " +
                "and the app row is hidden.", 12f, Ui.MUTED))

        // CHANGED (what): the long checkbox list of all apps is replaced by the 10 slots of
        // the focus screen (5 per row, 2 rows), laid out as they appear there.
        // (how) an empty slot is a dashed circle with a +; tapping it opens the app list. Tapping
        // an app selects it and shows Replace, Rename and Remove buttons below the slots.
        // (why) owner wants to organise the apps on the focus screen by hand, in a visible way.
        root.addView(Ui.text(this, "Apps on the focus screen (10 slots)", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 24), 0, Ui.dp(this@SettingsActivity, 8))
        })
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(grid)

        hint = Ui.text(this, "Tap + to add an app. Tap an app to replace, rename or remove it.", 12f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 12), 0, 0)
        }
        root.addView(hint)

        actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(this@SettingsActivity, 12), 0, 0)
            visibility = View.GONE
        }
        actionName = Ui.text(this, "", 15f, Ui.TEXT)
        actions.addView(actionName)
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@SettingsActivity, 8), 0, 0)
        }
        fun button(label: String, onClick: () -> Unit) {
            buttons.addView(Ui.button(this, label, Ui.BTN2, Ui.TEXT) { onClick() },
                LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f).apply { marginEnd = Ui.dp(this@SettingsActivity, 8) })
        }
        button("Replace") { if (selected >= 0) pickApp(selected) }
        button("Rename") { if (selected >= 0) askName(slots[selected]) }
        button("Remove") { removeSelected() }
        actions.addView(buttons)
        root.addView(actions)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(root)
        })
        Ui.applyBars(window)
        refreshGrid()
        loadApps()
    }

    // CHANGED (what): the two settings switches (Block mode, Strict mode) are created by one
    // helper, optionSwitch().
    // (how) it holds the setup both switches shared (label, colour, checked state, 16 dp top
    // / 4 dp bottom padding, change listener); each switch passes only its label, saved
    // value and what to do on change. Look and behaviour are the same as before.
    // (why) the same 8 lines were written out twice.
    private fun optionSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = label
        setTextColor(Ui.TEXT)
        isChecked = on
        setPadding(0, Ui.dp(this@SettingsActivity, 16), 0, Ui.dp(this@SettingsActivity, 4))
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }

    override fun onResume() {
        super.onResume()
        blockStatus.text = if (BlockService.isEnabled(this))
            "Accessibility is on. Only allowed apps open during focus time."
        else "Accessibility is off. Switch it on for Any Goal so blocking can work."
        val draw = BlockService.canDraw(this)
        overlayStatus.text = if (draw)
            "Display over other apps is on. Block mode covers the screen at once, so Home and Recents never show through."
        else "Display over other apps is off. Allow it so Home and Recents do not flash through in Block mode."
        overlayBtn.visibility = if (draw) View.GONE else View.VISIBLE
    }

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            Toast.makeText(this, "Open Android Settings > Apps > Any Goal > Display over other apps",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun askAccessibility() {
        AlertDialog.Builder(this)
            .setTitle("Turn on Any Goal in Accessibility")
            .setMessage("Open Accessibility settings, find Any Goal (Installed apps), and switch it on. " +
                "It is used only during focus time, to bring you back from apps that are not allowed.\n\n" +
                "If Android says \"Restricted setting\": App info > top-right menu > Allow restricted settings, then try again.")
            .setPositiveButton("Open settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Later", null)
            .show()
    }

    // ---------- slots ----------

    private fun save() = Prefs.setSlots(this, slots)

    private fun refreshGrid() {
        grid.removeAllViews()
        for (r in 0 until slots.size / PER_ROW) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until PER_ROW) {
                line.addView(slotView(r * PER_ROW + c),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            grid.addView(line)
        }
        val sel = selected >= 0 && slots[selected].isNotBlank()
        if (!sel) selected = -1
        hint.visibility = if (sel) View.GONE else View.VISIBLE
        actions.visibility = if (sel) View.VISIBLE else View.GONE
        if (sel) actionName.text = Prefs.appName(this, slots[selected])
    }

    private fun slotView(i: Int): View {
        val pkg = slots[i]
        val d = Ui.dp(this, 52)
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(this@SettingsActivity, 6), 0, Ui.dp(this@SettingsActivity, 6))
            setOnClickListener { onSlot(i) }
        }
        val circle = FrameLayout(this)
        val icon: Drawable? = if (pkg.isBlank()) null
        else try { packageManager.getApplicationIcon(pkg) } catch (e: Exception) { null }
        val circleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            val w = Ui.dp(this@SettingsActivity, 2)
            when {
                i == selected -> { setColor(Ui.CARD); setStroke(w, Ui.ACCENT) }
                icon != null -> setColor(Ui.CARD)
                else -> {   // empty slot: dashed outline
                    setColor(android.graphics.Color.TRANSPARENT)
                    setStroke(w, Ui.MUTED, Ui.dp(this@SettingsActivity, 4).toFloat(), Ui.dp(this@SettingsActivity, 4).toFloat())
                }
            }
        }
        circle.background = circleBg
        if (icon == null) {
            circle.addView(TextView(this).apply {
                text = "+"
                textSize = 26f
                setTextColor(Ui.MUTED)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(d, d))
        } else {
            val s = Ui.dp(this, 34)
            circle.addView(ImageView(this).apply { setImageDrawable(icon) },
                FrameLayout.LayoutParams(s, s, Gravity.CENTER))
        }
        cell.addView(circle, LinearLayout.LayoutParams(d, d))
        cell.addView(TextView(this).apply {
            text = if (icon != null) Prefs.appName(this@SettingsActivity, pkg) else " "
            textSize = 11f
            setTextColor(Ui.MUTED)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@SettingsActivity, 2), Ui.dp(this@SettingsActivity, 4), Ui.dp(this@SettingsActivity, 2), 0)
        })
        return cell
    }

    private fun onSlot(i: Int) {
        if (slots[i].isBlank()) {
            selected = -1
            pickApp(i)
        } else {
            selected = if (selected == i) -1 else i
            refreshGrid()
        }
    }

    private fun removeSelected() {
        if (selected < 0) return
        slots[selected] = ""
        selected = -1
        save()
        refreshGrid()
    }

    /** App list for one slot: choosing an app puts it there (adds, or replaces what was there). */
    private fun pickApp(slot: Int) {
        if (apps.isEmpty()) {
            Toast.makeText(this, "Loading apps, try again in a moment", Toast.LENGTH_SHORT).show()
            return
        }
        val taken = slots.filter { it.isNotBlank() }.toSet()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SettingsActivity, 16), Ui.dp(this@SettingsActivity, 8),
                Ui.dp(this@SettingsActivity, 16), Ui.dp(this@SettingsActivity, 8))
        }
        var dialog: AlertDialog? = null
        for (a in apps) {
            if (a.pkg in taken) continue   // each app can sit on one slot only
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@SettingsActivity, 8), 0, Ui.dp(this@SettingsActivity, 8))
                setOnClickListener {
                    slots[slot] = a.pkg
                    selected = -1
                    save()
                    dialog?.dismiss()
                    refreshGrid()
                }
            }
            val size = Ui.dp(this, 36)
            row.addView(ImageView(this).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(size, size))
            row.addView(Ui.text(this, a.label, 15f, Ui.TEXT).apply {
                setPadding(Ui.dp(this@SettingsActivity, 12), 0, 0, 0)
            })
            body.addView(row)
        }
        val shownDialog = AlertDialog.Builder(this)
            .setTitle(if (slots[slot].isBlank()) "Add an app" else "Replace with")
            .setView(ScrollView(this).apply { addView(body) })
            .setNegativeButton("Cancel", null)
            .create()
        dialog = shownDialog
        shownDialog.show()
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        Thread {
            val pm = packageManager
            val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(q, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
            runOnUiThread { apps = list }
        }.start()
    }

    private fun askName(pkg: String) {
        val input = EditText(this).apply {
            setText(Prefs.appName(this@SettingsActivity, pkg))
            setSelectAllOnFocus(true)
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("Name shown on the session screen")
            .setMessage("Leave empty to use \"${Prefs.systemName(this, pkg)}\".")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setCustomName(this, pkg, input.text.toString())
                refreshGrid()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
