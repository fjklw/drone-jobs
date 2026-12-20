package io.github.fjklw.jobs

import android.app.Application
import android.content.Context
import io.github.fjklw.jobs.data.GuideRepository
import io.github.fjklw.jobs.data.JobRepository
import io.github.fjklw.jobs.data.PostingFetcher
import io.github.fjklw.jobs.data.PrefsStore
import io.github.fjklw.jobs.work.DailyCheckWorker
import io.github.fjklw.jobs.work.Notifier

/** 앱 전체에서 하나씩만 쓰는 객체들 */
class AppContainer(context: Context) {
    val jobs = JobRepository(context.filesDir)
    val guide = GuideRepository(context.filesDir)
    val prefs = PrefsStore(context)
    val posting = PostingFetcher()
}

class JobsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannels(this)
        DailyCheckWorker.schedule(this)
    }
}
