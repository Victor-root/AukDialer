package auk.dialer.vroot.modal.data

/** How a tab's list is ordered. What is saved is the [Enum.ordinal], so new ones go at the end. */
enum class VoicemailSort { Newest, Oldest, Unread, Name }

enum class RecordingSort { Newest, Oldest, Longest, Name }

enum class FavoritesSort { Manual, Name, MostCalled }

/** Favorites as a grid of pictures, or as rows like the contacts'. */
enum class FavoritesLayout { Grid, List }

fun <E : Enum<E>> List<E>.atOrFirst(ordinal: Int): E = getOrElse(ordinal) { first() }
