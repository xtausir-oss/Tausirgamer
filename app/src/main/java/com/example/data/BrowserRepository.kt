package com.example.data

import kotlinx.coroutines.flow.Flow

class BrowserRepository(private val browserDao: BrowserDao) {

    // --- BOOKMARKS ---
    val allBookmarks: Flow<List<Bookmark>> = browserDao.getAllBookmarks()

    suspend fun addBookmark(title: String, url: String) {
        browserDao.insertBookmark(Bookmark(title = title, url = url))
    }

    suspend fun removeBookmark(bookmark: Bookmark) {
        browserDao.deleteBookmark(bookmark)
    }

    suspend fun removeBookmarkById(id: Long) {
        browserDao.deleteBookmarkById(id)
    }

    suspend fun isBookmarked(url: String): Boolean {
        return browserDao.findBookmarkByUrl(url) != null
    }


    // --- HISTORY ---
    val allHistory: Flow<List<HistoryItem>> = browserDao.getAllHistory()

    suspend fun addHistory(title: String, url: String) {
        // Prevent recording of empty URLs
        if (url.isNotBlank() && url != "about:blank") {
            browserDao.insertHistoryItem(HistoryItem(title = title, url = url))
        }
    }

    suspend fun removeHistory(item: HistoryItem) {
        browserDao.deleteHistoryItem(item)
    }

    suspend fun clearHistory() {
        browserDao.clearAllHistory()
    }


    // --- DOWNLOADS ---
    val allDownloads: Flow<List<DownloadItem>> = browserDao.getAllDownloads()

    suspend fun addDownload(fileName: String, url: String, localPath: String, fileSize: Long) {
        browserDao.insertDownload(
            DownloadItem(
                fileName = fileName,
                url = url,
                localPath = localPath,
                status = "COMPLETED", // Simulating complete or custom downloads
                fileSize = fileSize
            )
        )
    }

    suspend fun removeDownload(id: Long) {
        browserDao.deleteDownloadById(id)
    }
}
