package com.mrsogib.focus

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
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
 *  - how allowed apps are labelled (icon only / name only / both)
 *  - strict mode (screen pinning, no apps)
 *  - which apps are allowed, and a custom display name for each
 */
class SettingsActivity : Activity() {

    private class AppItem(val pkg: String, val label: String, val icon: Drawable)

    private lateinit var list: LinearLayout
    private lateinit var blockStatus: TextView
    private val allowed = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        allowed.addAll(Prefs.allowed(this))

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

        root.addView(optionSwitch("Strict mode (pin this screen, no apps at all)", Prefs.strict(this)) { b ->
            Prefs.setStrict(this, b)
        })
        root.addView(Ui.text(this,
            "Android asks you to confirm screen pinning. While pinned, other apps cannot open " +
                "and the app row is hidden.", 12f, Ui.MUTED))

        root.addView(Ui.text(this, "Allowed apps (up to 10, 5 per row)", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SettingsActivity, 24), 0, Ui.dp(this@SettingsActivity, 8))
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(Ui.text(this, "Loading apps...", 13f, Ui.MUTED))
        root.addView(list)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(root)
        })
        Ui.applyBars(window)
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

    @Suppress("DEPRECATION")
    private fun loadApps() {
        Thread {
            val pm = packageManager
            val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(q, 0)
                .filter { it.activityInfo.packageName != packageName }
                .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
            runOnUiThread { populate(apps) }
        }.start()
    }

    private fun populate(apps: List<AppItem>) {
        list.removeAllViews()
        for (a in apps) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@SettingsActivity, 6), 0, Ui.dp(this@SettingsActivity, 6))
            }
            val size = Ui.dp(this, 36)
            row.addView(ImageView(this).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(size, size))
            val name = Ui.text(this, shownName(a), 15f, Ui.TEXT).apply {
                setPadding(Ui.dp(this@SettingsActivity, 12), 0, 0, 0)
            }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val rename = Ui.text(this, "Rename", 13f, Ui.ACCENT).apply {
                setPadding(Ui.dp(this@SettingsActivity, 8), Ui.dp(this@SettingsActivity, 8),
                    Ui.dp(this@SettingsActivity, 8), Ui.dp(this@SettingsActivity, 8))
                visibility = if (a.pkg in allowed) View.VISIBLE else View.GONE
                setOnClickListener { askName(a, name) }
            }
            row.addView(rename)
            row.addView(CheckBox(this).apply {
                isChecked = a.pkg in allowed
                setOnCheckedChangeListener { _, on ->
                    if (on) {
                        if (a.pkg !in allowed && allowed.size >= 10) {
                            Toast.makeText(this@SettingsActivity, "Up to 10 apps (5 per row)", Toast.LENGTH_SHORT).show()
                            isChecked = false
                            return@setOnCheckedChangeListener
                        }
                        if (a.pkg !in allowed) allowed.add(a.pkg)
                        Prefs.setDefaultLabel(this@SettingsActivity, a.pkg, a.label)
                    } else {
                        allowed.remove(a.pkg)
                    }
                    Prefs.setAllowed(this@SettingsActivity, allowed)
                    rename.visibility = if (on) View.VISIBLE else View.GONE
                    name.text = shownName(a)
                }
            })
            list.addView(row)
        }
    }

    private fun shownName(a: AppItem): String =
        if (a.pkg in allowed || Prefs.hasCustomName(this, a.pkg)) {
            Prefs.setDefaultLabel(this, a.pkg, a.label)
            Prefs.appName(this, a.pkg)
        } else a.label

    private fun askName(a: AppItem, view: TextView) {
        val input = EditText(this).apply {
            setText(Prefs.appName(this@SettingsActivity, a.pkg))
            setSelectAllOnFocus(true)
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("Name shown on the session screen")
            .setMessage("Leave empty to use \"${a.label}\".")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setCustomName(this, a.pkg, input.text.toString())
                view.text = shownName(a)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
