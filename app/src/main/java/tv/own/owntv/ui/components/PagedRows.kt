package tv.own.owntv.ui.components

import androidx.paging.compose.LazyPagingItems

// A list that has just become shorter is still asked for its old last rows until it is laid out again. Paging's own
// itemKey, itemContentType and get() throw there and close the app; these answer "nothing" instead.

/** The row at [index], loading around it as it is shown; null while it is not read yet or is past the end. */
internal fun <T : Any> LazyPagingItems<T>.rowAt(index: Int): T? = if (index in 0 until itemCount) this[index] else null

/** The row at [index] without loading anything; null while it is not read yet or is past the end. */
internal fun <T : Any> LazyPagingItems<T>.peekRow(index: Int): T? = itemSnapshotList.getOrNull(index)

/** Keys for a lazy list's rows; a row with nothing in it gets a negative number, which no id is. */
internal fun <T : Any> LazyPagingItems<T>.rowKey(key: (T) -> Any): (Int) -> Any =
    { index -> peekRow(index)?.let(key) ?: -(index + 1L) }

/** [type] for the rows that are read, null for the others. */
internal fun <T : Any> LazyPagingItems<T>.rowType(type: Any): (Int) -> Any? =
    { index -> type.takeIf { peekRow(index) != null } }
