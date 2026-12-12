package com.example.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.model.ConversationThread

/**
 * Paging 3 PagingSource that slices large SMS conversation lists incrementally
 * so Jetpack Compose LazyColumn composes and retains only active viewport pages.
 */
class ConversationPagingSource(
    private val items: List<ConversationThread>
) : PagingSource<Int, ConversationThread>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ConversationThread> {
        val pageIndex = params.key ?: 0
        val pageSize = params.loadSize.coerceAtLeast(1)
        val fromIndex = pageIndex * pageSize

        if (fromIndex >= items.size) {
            return LoadResult.Page(
                data = emptyList(),
                prevKey = if (pageIndex > 0) pageIndex - 1 else null,
                nextKey = null
            )
        }

        val toIndex = (fromIndex + pageSize).coerceAtMost(items.size)
        val slice = items.subList(fromIndex, toIndex)

        return LoadResult.Page(
            data = slice,
            prevKey = if (pageIndex > 0) pageIndex - 1 else null,
            nextKey = if (toIndex < items.size) pageIndex + 1 else null
        )
    }

    override fun getRefreshKey(state: PagingState<Int, ConversationThread>): Int? {
        val anchorPosition = state.anchorPosition ?: return null
        val pageSize = state.config.pageSize.coerceAtLeast(1)
        return (anchorPosition / pageSize).coerceAtLeast(0)
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 30
        const val DEFAULT_PREFETCH_DISTANCE = 15
        const val DEFAULT_INITIAL_LOAD_SIZE = 45
    }
}
