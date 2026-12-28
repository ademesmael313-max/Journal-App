package com.ledgerline.app.domain.replay

/**
 * Pure pager-position state for a replay session: a queue of stories, each
 * with a variable number of cards, flattened into pages. The current page
 * is clamped on construction so a page index restored after rotation or
 * process death (when the queue may have shrunk) always lands somewhere
 * valid. The ViewModel persists the page into SavedStateHandle.
 */
class ReplayQueueState(
    val cardCounts: List<Int>,
    initialPage: Int = 0,
) {
    val totalPages: Int = cardCounts.sum()

    var page: Int = if (totalPages == 0) 0 else initialPage.coerceIn(0, totalPages - 1)
        private set

    val storyCount: Int get() = cardCounts.size

    fun storyIndexAt(page: Int): Int {
        if (cardCounts.isEmpty()) return 0
        val target = page.coerceIn(0, totalPages - 1)
        var remaining = target
        cardCounts.forEachIndexed { index, count ->
            if (remaining < count) return index
            remaining -= count
        }
        return cardCounts.lastIndex
    }

    fun cardIndexAt(page: Int): Int {
        if (cardCounts.isEmpty()) return 0
        val target = page.coerceIn(0, totalPages - 1)
        var remaining = target
        for (count in cardCounts) {
            if (remaining < count) return remaining
            remaining -= count
        }
        return 0
    }

    fun pageAt(storyIndex: Int, cardIndex: Int): Int {
        if (cardCounts.isEmpty()) return 0
        val story = storyIndex.coerceIn(0, cardCounts.lastIndex)
        val start = cardCounts.take(story).sum()
        val card = cardIndex.coerceIn(0, (cardCounts[story] - 1).coerceAtLeast(0))
        return start + card
    }

    /** Jumps to [page] (clamped) and returns the effective page. */
    fun goTo(page: Int): Int {
        this.page = if (totalPages == 0) 0 else page.coerceIn(0, totalPages - 1)
        return this.page
    }

    /** First page of the story after [storyIndex], or null when none exists. */
    fun nextStoryStartPage(storyIndex: Int): Int? {
        if (storyIndex < 0 || storyIndex >= cardCounts.lastIndex) return null
        return pageAt(storyIndex + 1, 0)
    }
}
