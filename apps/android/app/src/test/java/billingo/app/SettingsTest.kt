package billingo.app

import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.MemoryStore
import billingo.app.data.NoPrefix
import billingo.app.data.Shop
import billingo.app.ui.items.ItemSwitches
import billingo.app.ui.settings.SettingsMaths
import billingo.app.ui.settings.SettingsMaths.BizProblem
import billingo.app.ui.settings.SettingsMaths.CodeProblem
import billingo.app.ui.settings.SettingsMaths.PrefixProblem
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Settings (step 8.10, part 1): the checks before saving, and what is sent to the server. */
class SettingsTest {
    private val shop = SettingsMaths.biz(Shop(id = "b", name = "Gupta Traders", shortName = "Gupta", ownerName = "Asha Gupta", stateCode = "09", gstin = "09ABCDE1234F1Z5", pin = "208001"))

    @Test fun `business details - the web's checks`() {
        fun p(b: SettingsMaths.Biz) = SettingsMaths.problem(SettingsMaths.tidy(b), shop)
        assertNull(p(shop))
        assertEquals(BizProblem.Name, p(shop.copy(name = "  ")))
        assertEquals(BizProblem.Owner, p(shop.copy(owner = "")))
        assertEquals(BizProblem.Email, p(shop.copy(email = "gupta@")))
        assertEquals(BizProblem.Gstin, p(shop.copy(gstin = "09ABCDE1234F1Z")))
        assertEquals(BizProblem.State, p(shop.copy(state = "07")))
        assertEquals(BizProblem.Pin, p(shop.copy(pin = "2080")))
        assertNull(p(shop.copy(gstin = "", state = "07", pin = "")))
        assertNull(p(shop.copy(gstin = " 09abcde1234f1z5 ")))
    }

    @Test fun `business details - only what changed is sent, so a saved GSTIN does not switch GST on again`() {
        assertTrue(SettingsMaths.changes(shop, shop).isEmpty())
        assertEquals("""{"phone":"98390 00000"}""", SettingsMaths.changes(shop.copy(phone = "98390 00000"), shop).toString())
        // the name takes the short name along, or the server would make a new one
        assertEquals("""{"name":"Gupta And Sons","short":"Gupta"}""", SettingsMaths.changes(shop.copy(name = "Gupta And Sons"), shop).toString())
        assertEquals("""{"gstin":"07ABCDE1234F1Z5","state":"07"}""", SettingsMaths.changes(shop.copy(gstin = "07ABCDE1234F1Z5", state = "07"), shop).toString())
    }

    @Test fun `prefixes - letters, the same one, and two that could make the same number`() {
        val have = listOf(NoPrefix("1", "INV-", active = true, used = 9), NoPrefix("2", "A"))
        assertNull(SettingsMaths.prefixProblem("INV/26-", have))
        assertEquals(PrefixProblem.Letters, SettingsMaths.prefixProblem("INV 26", have))
        assertEquals(PrefixProblem.Letters, SettingsMaths.prefixProblem("ABCDEFGHIJK", have))
        assertEquals(PrefixProblem.Same("INV-"), SettingsMaths.prefixProblem("inv-", have))
        assertEquals(PrefixProblem.Clash("A"), SettingsMaths.prefixProblem("A1", have))
        // changing one doesn't clash with itself
        assertNull(SettingsMaths.prefixProblem("A1", have, exceptId = "2"))
        // "None" (empty) and a prefix of digits only
        assertTrue(SettingsMaths.clash("", "26")); assertFalse(SettingsMaths.clash("", "INV-"))
        assertEquals("INV/26-0001", SettingsMaths.firstNumber("INV/26-"))
    }

    @Test fun `passcode - 4 to 6 digits, typed twice`() {
        assertEquals("1234", SettingsMaths.digits("1a2 34")); assertEquals("123456", SettingsMaths.digits("12345678"))
        assertEquals(CodeProblem.Digits, SettingsMaths.codeProblem("123", "123"))
        assertEquals(CodeProblem.Again, SettingsMaths.codeProblem("1234", "1235"))
        assertNull(SettingsMaths.codeProblem("123456", "123456"))
    }

    @Test fun `tax rates - from 0 to 100, two decimals`() {
        assertEquals("18", SettingsMaths.taxRate("18.00")); assertEquals("0.25", SettingsMaths.taxRate(" 0.25 ")); assertEquals("0", SettingsMaths.taxRate("0")); assertEquals("100", SettingsMaths.taxRate("100"))
        for (bad in listOf("", "100.01", "-1", "1.234", "abc", ".")) assertNull(bad, SettingsMaths.taxRate(bad))
        assertEquals("9", SettingsMaths.half("18")); assertEquals("0.125", SettingsMaths.half("0.25")); assertEquals("0", SettingsMaths.half("0"))
        assertEquals("AB", SettingsMaths.codePrefix("a1 b-"))
    }

    /** the same results as toggleFeature and toggleItemField in packages/shared/src/features.ts */
    @Test fun `item switches - what goes together`() {
        assertEquals(listOf("batch_no", "exp_date"), ItemSwitches.toggle(emptyList(), "exp_date", true))
        assertEquals("batch_no", ItemSwitches.also(emptyList(), "exp_date", true))
        val batch = listOf("batch_no", "exp_date", "mfg_date")
        assertEquals(listOf("exp_date", "mfg_date"), ItemSwitches.neededBy(batch, "batch_no"))
        assertEquals(batch, ItemSwitches.toggle(batch, "batch_no", false))
        assertEquals(listOf("batch_no", "mfg_date"), ItemSwitches.toggle(batch, "exp_date", false))
        // Brand takes Series away; Series brings Brand back; Brand alone comes back alone
        assertEquals(listOf("no_brand", "no_series"), ItemSwitches.toggle(emptyList(), "brand", false))
        assertEquals(emptyList<String>(), ItemSwitches.toggle(listOf("no_brand", "no_series"), "series", true))
        assertEquals(listOf("no_series"), ItemSwitches.toggle(listOf("no_brand", "no_series"), "brand", true))
        assertEquals(listOf("mrp", "no_category"), ItemSwitches.toggle(listOf("mrp"), "category", false))
        assertTrue(ItemSwitches.on(emptyList(), "category")); assertFalse(ItemSwitches.on(emptyList(), "mrp"))
    }

    @Test fun `item options - only what differs from the usual is kept`() {
        val a = ItemSwitches.withLabel(null, "batch", " Lot ")
        assertEquals("""{"labels":{"batch":"Lot"}}""", a.toString()); assertEquals("Lot", ItemSwitches.label(a, "batch")); assertEquals("Expiry", ItemSwitches.label(a, "exp"))
        val b = ItemSwitches.withOption(a, "defaultUnit", "BOX")
        assertEquals("BOX", ItemSwitches.unit(b)); assertEquals("Lot", ItemSwitches.label(b, "batch"))
        assertEquals("""{"labels":{}}""", ItemSwitches.withOption(ItemSwitches.withLabel(b, "batch", ""), "defaultUnit", "PCS").toString())
        assertEquals("""{"labels":{},"expFormat":"mm/yy"}""", ItemSwitches.withOption(null, "expFormat", "mm/yy").toString())
    }

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    @Test fun `the calls - a switch, a prefix, the passcode and a wrong one`() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            val api = Api(server.url("/").toString(), MemoryStore())
            server.enqueue(json(200, """{"gstEnabled":true,"data":{}}"""))
            api.saveSettings(buildJsonObject { put("txnCash", true) })
            server.takeRequest().let { assertEquals("PATCH", it.method); assertEquals("/api/settings", it.path); assertEquals("""{"data":{"txnCash":true}}""", it.body.readUtf8()) }

            server.enqueue(json(201, """{"business":"G","types":[{"docType":"invoice","label":"Sale","prefixes":[{"id":"p","prefix":"S-","active":true,"used":0,"next":"S-0001"}]}]}"""))
            assertEquals("S-0001", api.addPrefix("invoice", "S-").types.single().prefixes.single().next)
            assertEquals("""{"docType":"invoice","prefix":"S-","active":true}""", server.takeRequest().body.readUtf8())

            server.enqueue(json(200, """{"set":true,"enabled":true}"""))
            assertTrue(api.passcodeOn().enabled)
            assertEquals("{}", server.takeRequest().body.readUtf8())

            server.enqueue(json(403, """{"message":"Wrong passcode. 4 tries left.","code":"passcode"}"""))
            try { api.passcodeOff("9999"); fail() } catch (e: ApiError) { assertEquals(Api.PASSCODE, e.code); assertEquals("Wrong passcode. 4 tries left.", e.message) }
        } finally { server.shutdown() }
    }
}
