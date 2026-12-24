package io.github.fjklw.jobs

import android.app.Application
import android.content.Context
import io.github.fjklw.expo.data.EventRepository
import io.github.fjklw.expo.data.PrefsStore as ExpoPrefsStore
import io.github.fjklw.expo.work.DailyCheckWorker as ExpoCheckWorker
import io.github.fjklw.expo.work.Notifier as ExpoNotifier
import io.github.fjklw.jobs.data.GuideRepository
import io.github.fjklw.jobs.data.JobRepository
import io.github.fjklw.jobs.data.Market
import io.github.fjklw.jobs.data.PostingFetcher
import io.github.fjklw.jobs.data.PrefsStore
import io.github.fjklw.jobs.data.Translator
import io.github.fjklw.jobs.work.DailyCheckWorker
import io.github.fjklw.jobs.work.Notifier

/** 앱 전체에서 하나씩만 쓰는 객체들 */
class AppContainer(context: Context) {
    val jobs = JobRepository(context.filesDir)
    val guide = GuideRepository(context.filesDir)
    val prefs = PrefsStore(context)
    val posting = PostingFetcher()
    // 해외 탭: 데이터 파일과 ☆·알림 설정을 따로
    val globalJobs = JobRepository(context.filesDir, Market.GLOBAL)
    val globalPrefs = PrefsStore(context, Market.GLOBAL.prefix)
    val translator = Translator(context)     // 해외 공고 한국어 번역 (기기 안)

    fun jobs(m: Market) = if (m.global) globalJobs else jobs
    fun prefs(m: Market) = if (m.global) globalPrefs else prefs
}

/** 박람회 탭이 쓰는 것. 저장소와 하루 한 번 확인은 채용과 따로 돈다 */
class ExpoContainer(context: Context) {
    val events = EventRepository(context.filesDir)
    val prefs = ExpoPrefsStore(context)
}

class JobsApp : Application() {
    lateinit var container: AppContainer
        private set
    lateinit var expo: ExpoContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannels(this)
        DailyCheckWorker.schedule(this)
        expo = ExpoContainer(this)
        ExpoNotifier.createChannels(this)
        ExpoCheckWorker.schedule(this)
    }
}
