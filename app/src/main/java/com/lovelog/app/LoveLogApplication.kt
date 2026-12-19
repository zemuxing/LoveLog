package com.lovelog.app

import android.app.Application
import com.lovelog.app.data.AppRepository

class LoveLogApplication : Application() {
    val repository: AppRepository by lazy { AppRepository(this) }
}
