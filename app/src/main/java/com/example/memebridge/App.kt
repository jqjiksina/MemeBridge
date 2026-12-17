package com.example.memebridge

import android.app.Application
import rikka.shizuku.ShizukuProvider

class App : Application() {
        override fun onCreate() {
                    super.onCreate()
                            ShizukuProvider.enableMultiProcessSupport(false)
        }
}
        }
}