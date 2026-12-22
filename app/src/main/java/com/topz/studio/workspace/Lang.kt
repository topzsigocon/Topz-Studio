package com.topz.studio.workspace

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.topz.studio.i18n.I18n

/** Language setting (English is the default) and helpers that translate views, dialogs and toasts. */
object Lang {
    val current get() = I18n.lang

    fun load(ctx: Context) {
        val l = I18n.Lang.fromKey(try { ctx.getSharedPreferences("topz_theme", Context.MODE_PRIVATE).getString("lang", "en") } catch (e: Exception) { "en" })
        apply(ctx, l, false)
    }

    fun set(ctx: Context, l: I18n.Lang) = apply(ctx, l, true)

    private fun apply(ctx: Context, l: I18n.Lang, save: Boolean) {
        val text = l.asset?.let { a -> try { ctx.assets.open(a).use { it.readBytes().toString(Charsets.UTF_8) } } catch (e: Exception) { null } }
        I18n.use(l, text)
        if (save) try { ctx.getSharedPreferences("topz_theme", Context.MODE_PRIVATE).edit().putString("lang", I18n.lang.key).apply() } catch (e: Exception) { }
    }

    fun tr(s: String): String = I18n.tr(s)
    fun tr(s: CharSequence?): CharSequence? = if (s == null) null else I18n.tr(s.toString())

    /** Translate every label in a view tree. Views tagged "user" (layer and brush names) and text fields are left alone. */
    fun view(v: View?) {
        if (v == null || I18n.lang == I18n.Lang.EN) return
        if (v.tag == "user") return
        if (v is TextView && v !is EditText) {
            val t = v.text?.toString() ?: ""
            if (t.isNotEmpty()) { val r = I18n.tr(t); if (r != t) v.text = r }
        }
        if (v is TextView) {
            val h = v.hint?.toString() ?: ""
            if (h.isNotEmpty()) { val r = I18n.tr(h); if (r != h) v.hint = r }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) view(v.getChildAt(i))
    }
}

/** AlertDialog builder that translates its title, message, items and buttons. */
class TrBuilder(ctx: Context, theme: Int) : AlertDialog.Builder(ctx, theme) {
    override fun setTitle(title: CharSequence?): AlertDialog.Builder = super.setTitle(Lang.tr(title))
    override fun setMessage(message: CharSequence?): AlertDialog.Builder = super.setMessage(Lang.tr(message))
    override fun setItems(items: Array<out CharSequence>?, listener: DialogInterface.OnClickListener?): AlertDialog.Builder =
        super.setItems(items?.map { Lang.tr(it) ?: "" }?.toTypedArray<CharSequence>(), listener)
    override fun setPositiveButton(text: CharSequence?, listener: DialogInterface.OnClickListener?): AlertDialog.Builder = super.setPositiveButton(Lang.tr(text), listener)
    override fun setNegativeButton(text: CharSequence?, listener: DialogInterface.OnClickListener?): AlertDialog.Builder = super.setNegativeButton(Lang.tr(text), listener)
    override fun setNeutralButton(text: CharSequence?, listener: DialogInterface.OnClickListener?): AlertDialog.Builder = super.setNeutralButton(Lang.tr(text), listener)
    override fun setView(view: View?): AlertDialog.Builder { Lang.view(view); return super.setView(view) }
}

fun trBuilder(ctx: Context): AlertDialog.Builder = TrBuilder(ctx, Theme.dialogStyle())
