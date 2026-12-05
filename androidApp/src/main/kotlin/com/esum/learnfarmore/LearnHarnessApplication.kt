package com.esum.learnfarmore

import android.app.Application
import com.chuckerteam.chucker.api.ChuckerInterceptor
import com.esum.learnfarmore.AppContainer.Companion.installDefaultTimeouts
import com.esum.learnfarmore.data.AndroidSecretStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

class LearnHarnessApplication : Application() {
    val container: AppContainer by lazy {
        val httpClient = HttpClient(OkHttp) {
            installDefaultTimeouts()
            engine {
                addInterceptor(ChuckerInterceptor(this@LearnHarnessApplication))
            }
        }
        AppContainer(filesDir.absolutePath, AndroidSecretStore(this), http = httpClient)
    }
}
