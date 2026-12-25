package billingo.app.data

/**
 * What the signed-in person may do (step 8.10b). The server decides it (GET /me › permissions) and checks
 * every call again; the phone only leaves out what would be refused, the same as the web's can(...).
 */
class Rights(private val own: Set<String>?) {
    /** any one of these is enough */
    operator fun invoke(vararg any: String): Boolean = own == null || any.any { it in own }

    /** their own document, or anyone's with "Edit all" */
    fun edits(mine: Boolean): Boolean = mine || this("sales.edit_all")

    companion object {
        /** nothing hidden: previews, and a server too old to say */
        val All = Rights(null)
        fun of(me: Me): Rights = if (me.permissions.isEmpty()) All else Rights(me.permissions.toSet())
    }
}
