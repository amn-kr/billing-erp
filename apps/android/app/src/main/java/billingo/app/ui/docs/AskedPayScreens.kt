package billingo.app.ui.docs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.AskedPayment
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.money.FormBox
import billingo.app.ui.money.hindi
import billingo.app.ui.money.m2
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ButtonRow
import billingo.app.ui.parts.Due
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.Loaded
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.print.PFmt
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.TL
import billingo.app.ui.salesman.End
import billingo.app.ui.team.CardBtn
import billingo.app.ui.team.NavyCard
import billingo.app.ui.team.Tl2
import billingo.app.ui.team.clearOfBar
import billingo.app.ui.theme.Colours
import java.math.BigDecimal
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/* Payments the salesmen took (step 8.10b, design V.pays and V.pay): they enter the books only when approved. */

@Composable
private fun AskedBadge(status: String, long: Boolean = false) = when (status) {
    "pending" -> Badge(stringResource(if (long) R.string.rq_pending_long else R.string.rq_pending), BadgeKind.Credit)
    "approved" -> Badge(stringResource(R.string.rq_approved), BadgeKind.Paid)
    "rejected" -> Badge(stringResource(R.string.rq_rejected), BadgeKind.Due)
    else -> Badge(stringResource(R.string.rq_deleted), BadgeKind.Grey, struck = true)
}

/** Waiting: the sum on a navy card, then each payment with Reject and Approve. Decided: a plain list. */
internal fun LazyListScope.askedRows(list: Loaded<List<AskedPayment>>, shown: List<AskedPayment>, waiting: Boolean, api: Api, hi: Boolean, onOpen: (AskedPayment) -> Unit, onReject: (AskedPayment) -> Unit, onChanged: () -> Unit) {
    if (list.data == null) { item { Waiting(list) }; return }
    if (shown.isEmpty()) {
        item { EmptyState(Icons.Check, stringResource(if (waiting) R.string.rq_none else R.string.rq_none_done), stringResource(if (waiting) R.string.rq_none_sub else R.string.rq_none_done_sub), null, null) }
        return
    }
    if (waiting) item(key = "sum") {
        NavyCard(stringResource(R.string.rq_sum), "₹" + m2(shown.fold(BigDecimal.ZERO) { a, x -> a + DocMaths.num(x.amount) })) { T(stringResource(R.string.rq_sum_sub), size = 13.sp, colour = Colours.Selected) }
    }
    items(shown, key = { it.id }) { p ->
        CardBtn({ onOpen(p) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T(p.party.name, weight = FontWeight.SemiBold, oneLine = true)
                    T(p.number + " | " + Format.date(p.date, hi), size = 12.sp, colour = Colours.Text3)
                    if (p.by.isNotBlank()) T(stringResource(R.string.so_taken, p.by) + " · " + modeName(p.mode), size = 12.sp, colour = Colours.Text3)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T("↓ ₹" + m2(DocMaths.num(p.amount)), weight = FontWeight.Bold, colour = if (p.status == "rejected" || p.status == "deleted") Colours.Text3 else Colours.Green, numbers = true, oneLine = true)
                    if (!waiting) AskedBadge(p.status)
                }
            }
            if (waiting) Decide(api, p, { onReject(p) }, onChanged)
        }
    }
}

/** Reject (with a reason if you like) and Approve. */
@Composable
private fun Decide(api: Api, p: AskedPayment, onReject: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    ButtonRow {
        Btn(stringResource(R.string.rq_reject), onReject, Modifier.weight(1f), Kind.Line, Icons.Close)
        Btn(stringResource(R.string.rq_approve), { g.run { api.decidePayment(p.id, "approve"); say(ctx, ctx.getString(R.string.rq_ok_done, p.number)); onChanged() } }, Modifier.weight(1f), Kind.Green, Icons.Check, busy = g.busy)
    }
}

/** Reject a payment, with a reason for the salesman if you like. */
@Composable
internal fun RejectBox(api: Api, p: AskedPayment, onClose: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var why by rememberSaveable { mutableStateOf("") }
    FormBox(
        stringResource(R.string.rq_reject_q, p.number), p.party.name + " · ↓ ₹" + m2(DocMaths.num(p.amount)) + "\n" + stringResource(R.string.rq_reject_text),
        stringResource(R.string.keep), stringResource(R.string.rq_reject), onClose,
        { g.run { api.decidePayment(p.id, "reject", buildJsonObject { put("note", why.trim()) }); say(ctx, ctx.getString(R.string.rq_no_done, p.number)); onClose(); onChanged() } }, g.busy, danger = true,
    ) { Field(stringResource(R.string.rq_why), why, { why = it.take(200) }) }
}

/** One payment's page: how it was paid, who took it, what the customer owes now, and what can be done with it. */
@Composable
fun AskedPayScreen(api: Api, id: String, number: String, version: Int, onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val list = load(version = version) { api.askedPayments() }
    val parties = load(version = version) { api.partiesFull() }
    val g = rememberGuard()
    var no by rememberSaveable { mutableStateOf(false) }
    val p = list.data?.firstOrNull { it.id == id }
    val phone = p?.party?.phone?.takeIf { it.isNotBlank() }
    Box(Modifier.fillMaxSize()) {
    Frame(number, p?.let { Format.date(it.date, hi) }, onBack, foot = if (p == null || p.status != "pending" && !(p.status == "approved" && phone != null)) null else ({
        if (p.status == "pending") Column(Modifier.weight(1f)) { Decide(api, p, { no = true }, onChanged) }
        else Btn(stringResource(R.string.pr_send_wa), { sendReceipt(ctx, phone, askedMessage(p)) }, Modifier.weight(1f), Kind.Green, Icons.Chat)
    })) {
        if (p == null) { if (list.data == null) Waiting(list) else T(stringResource(R.string.rq_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
        Column(Modifier.fillMaxSize().clearOfBar(p.status == "rejected").verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BoxCol {
                Row(verticalAlignment = Alignment.CenterVertically) { T(stringResource(R.string.rq_amount), Modifier.weight(1f), size = 13.sp, colour = Colours.Text2); AskedBadge(p.status, long = true) }
                T("₹" + m2(DocMaths.num(p.amount)), size = 24.sp, weight = FontWeight.Bold, colour = Colours.Green, numbers = true, oneLine = true)
            }
            PartyCard(p.party.name) { onParty(p.party.id, p.party.name) }
            BoxCol {
                TL(stringResource(R.string.rq_paid_by), modeName(p.mode))
                if (p.reference.isNotBlank()) Tl2(stringResource(R.string.rq_ref), p.reference)
                if (p.by.isNotBlank()) TL(stringResource(R.string.so_taken_by), p.by)
                parties.data?.firstOrNull { it.id == p.party.id }?.let { x ->
                    TL(stringResource(R.string.rq_dues), if (x.balance.signum() > 0) "↓ ₹" + m2(x.balance) else stringResource(R.string.so_no_dues), if (x.balance.signum() > 0) Colours.Green else Colours.Text2)
                }
                if (p.note.isNotBlank()) Tl2(stringResource(R.string.rq_reason), p.note)
                if (p.notes.isNotBlank()) Tl2(stringResource(R.string.so_note_l), p.notes)
            }
            T(stringResource(when (p.status) { "pending" -> R.string.rq_h_wait; "approved" -> R.string.rq_h_ok; "rejected" -> R.string.rq_h_no; else -> R.string.rq_h_del }), size = 12.sp, colour = Colours.Text3)
            if (p.status == "pending" && phone != null) Btn(stringResource(R.string.pr_send_wa), { sendReceipt(ctx, phone, askedMessage(p)) }, Modifier.fillMaxWidth(), Kind.Line, Icons.Chat)
            if (p.status != "deleted") {
                val who = p.by.ifBlank { "—" }
                if (p.editAllowed) Row(verticalAlignment = Alignment.CenterVertically) { Badge(stringResource(R.string.rq_edit_on), BadgeKind.Info, icon = Icons.Check) }
                else Btn(stringResource(R.string.rq_edit), { g.run { api.decidePayment(p.id, "allow-edit"); say(ctx, ctx.getString(R.string.rq_edit_done, who, p.number)); onChanged() } }, Modifier.fillMaxWidth(), Kind.Line, Icons.Edit, busy = g.busy)
                T(stringResource(R.string.rq_edit_hint, who), size = 12.sp, colour = Colours.Text3)
            }
        }
    }
    if (no && p != null) RejectBox(api, p, { no = false }, onChanged)
    }
}

/** The web's WhatsApp receipt for it: one that still waits says so. */
internal fun askedMessage(p: AskedPayment): String =
    "Dear ${p.party.name}, we have received ${Format.inr(DocMaths.num(p.amount))} by ${p.mode}${if (p.reference.isNotBlank()) " (ref ${p.reference})" else ""} on ${PFmt.dmy(p.date)}. " +
        "Receipt ${p.number}${if (p.status == "pending") " (Pending confirmation)" else ""}. Thank you!"
