package com.quadcore.trickclick

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ana ekrandaki "Kontrol edilen mesajlar" listesi. */
class MessageAdapter(private val onClick: (CheckedMessage) -> Unit) :
    RecyclerView.Adapter<MessageAdapter.Holder>() {

    private var items: List<CheckedMessage> = emptyList()
    private val timeFormat = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("tr"))

    fun submit(list: List<CheckedMessage>) {
        items = list
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val sender: TextView = view.findViewById(R.id.sender)
        val pill: TextView = view.findViewById(R.id.levelPill)
        val preview: TextView = view.findViewById(R.id.preview)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val m = items[position]
        val ctx = holder.itemView.context
        val source = when (m.source) { "sms" -> "SMS"; "share" -> "Paylaşılan"; else -> "Elle" }
        holder.sender.text = "${m.sender.ifBlank { source }} · ${timeFormat.format(Date(m.time))}"
        holder.preview.text = m.text
        holder.pill.text = if (m.result != null) "${LevelStyle.emoji(m.level)} ${m.label} · ${m.score}" else "❔ Kontrol edilemedi"
        holder.pill.setTextColor(LevelStyle.textColor(ctx, m.level))
        holder.pill.backgroundTintList = ColorStateList.valueOf(LevelStyle.backgroundColor(ctx, m.level))
        holder.itemView.setOnClickListener { onClick(m) }
    }
}
