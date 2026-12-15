package com.sorbos.fitness

import android.app.Application
import androidx.room.Room
import com.sorbos.fitness.data.FitnessDb
import com.sorbos.fitness.data.FitnessRepository
import com.sorbos.fitness.rest.RestTimer

class FitnessApp : Application() {
    companion object {
        const val DB_NAME = "fitness.db"
    }

    val database: FitnessDb by lazy { Room.databaseBuilder(this, FitnessDb::class.java, DB_NAME).build() }
    val repository: FitnessRepository by lazy { FitnessRepository(database) }

    override fun onCreate() {
        super.onCreate()
        RestTimer.createChannel(this)
    }
}
