package dev.cardiag.asking

/** The ids and the one window of ISO-TP over CAN as OBD-II uses it (ISO 15765-4), as firmware/core/can_ids.h has them. */
object IsoTp {
    /** The functional broadcast: a request every OBD module may answer. */
    const val FUNCTIONAL = 0x7DF

    /** The eight ids a reply to [FUNCTIONAL] may come on. */
    val BROADCAST_REPLIES = FUNCTIONAL + 9..FUNCTIONAL + 16

    /** The request ids a module can be asked on by name. [FUNCTIONAL] is among them. */
    val MODULE_IDS = 0x700..0x7F7

    /** A module asked on X answers on X + 8. */
    const val REPLY_OFFSET = 8

    /** The first byte of a flow control frame: "go on, send the rest". */
    const val FLOW_CONTROL: Byte = 0x30

    /** How long a reply may still come after a "please wait" (7F xx 78). */
    const val PLEASE_WAIT_MS = 5_500L
}
