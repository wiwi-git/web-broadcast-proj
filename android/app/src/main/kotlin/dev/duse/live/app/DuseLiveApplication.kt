package dev.duse.live.app

import android.app.Application
import androidx.compose.runtime.snapshotFlow
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import dev.duse.live.controllers.BroadcastController
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class DuseLiveApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        followLongWork()
        container.scope.launch {
            // 로그인한 회원이 바뀌면 이 기기의 알림 등록을 그 회원으로 옮긴다
            snapshotFlow { container.session.member?.id }.distinctUntilChanged().collect { container.push.sync() }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).crossfade(true).build()

    /** 방송과 업로드는 화면을 떠나도 이어진다. 그동안 포그라운드 서비스(진행 알림)로 앱이 멈추지 않게 한다 */
    private fun followLongWork() {
        val scope = container.scope
        scope.launch {
            snapshotFlow { container.broadcast.isTransmitting }.distinctUntilChanged().collect { on ->
                if (on) BroadcastService.start(this@DuseLiveApplication) else BroadcastService.stop(this@DuseLiveApplication)
            }
        }
        scope.launch {
            snapshotFlow { container.upload.isUploading }.distinctUntilChanged().collect { on ->
                if (on) UploadService.start(this@DuseLiveApplication) else UploadService.stop(this@DuseLiveApplication)
            }
        }
        scope.launch {
            // 다른 탭을 보는 동안에도 서버가 방송을 끝냈는지 본다
            snapshotFlow { container.broadcast.phase }.collectLatest {
                if (it is BroadcastController.Phase.OnAir) container.broadcast.watchOnAir()
            }
        }
    }
}
