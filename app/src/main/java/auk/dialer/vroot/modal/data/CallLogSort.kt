package auk.dialer.vroot.modal.data

/** How the recents list is ordered. [ordinal] is what is saved, so new ones go at the end. */
enum class CallLogSort {
    Newest,
    Oldest,
    MostCalled,
    Name;

    /** One row per contact or number, instead of the calls in the order they happened. */
    val foldsByNumber: Boolean get() = this == MostCalled || this == Name

    companion object {
        fun fromOrdinal(value: Int): CallLogSort = entries.getOrElse(value) { Newest }
    }
}
