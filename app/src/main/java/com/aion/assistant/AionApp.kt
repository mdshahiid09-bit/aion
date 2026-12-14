package com.aion.assistant

import android.app.Application
import com.aion.assistant.data.db.AionDatabase

class AionApp : Application() {
    val database: AionDatabase by lazy { AionDatabase.getInstance(this) }
}
