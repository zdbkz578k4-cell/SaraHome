package com.example.duohome.tube

import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.sharedutils.rx.RxHelper
import com.liskovsoft.youtubeapi.app.AppService
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.SearchSectionMediaGroup
import com.liskovsoft.youtubeapi.search.v2.SearchApi
import com.liskovsoft.youtubeapi.search.v2.gen.getSections
import io.reactivex.Observable

/**
 * A search ranked by views, as YouTube's filter «sort by view count» does: SmartTube's own search options cannot
 * put that rank together with a date, and a section filled by relevance alone brings tag-stuffed and fringe videos
 * to the top. The same request as SmartTube's search (its TV client and visitor), with YouTube's filter code.
 */
object TubeSearch {
    /** Videos only, most viewed first, uploaded this week, today, this month; or live now, most watched first. */
    const val WEEK = "CAMSBAgDEAE%3D"
    const val TODAY = "CAMSBAgCEAE%3D"
    const val MONTH = "CAMSBAgEEAE%3D"
    const val LIVE = "CAMSBBABQAE%3D"

    private val api: SearchApi by lazy { RetrofitHelper.create(SearchApi::class.java) }

    @JvmStatic
    fun observe(text: String, filter: String): Observable<List<MediaGroup>> =
        RxHelper.fromCallable { search(text, filter) }

    private fun search(text: String, filter: String): List<MediaGroup>? {
        val words = text.replace("\\", "").replace("\"", "\\\"")
        val call = api.getSearchResult(PostDataHelper.createQueryTV("\"query\":\"$words\",\"params\":\"$filter\""),
            AppService.instance().visitorData)
        // A Call runs once: the retry without the account needs its copy.
        val result = RetrofitHelper.get(call) ?: RetrofitHelper.get(call.clone(), false)
        return result?.getSections()?.mapNotNull { it?.let { section -> SearchSectionMediaGroup(section) } }
    }
}
