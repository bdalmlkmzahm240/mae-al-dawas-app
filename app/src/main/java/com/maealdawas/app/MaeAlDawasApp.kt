package com.maealdawas.app

import android.app.Application
import com.maealdawas.app.data.SupabaseClient

class MaeAlDawasApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SupabaseClient.initialize(this)
    }
}
