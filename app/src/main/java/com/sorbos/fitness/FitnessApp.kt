package com.sorbos.fitness

import android.app.Application
import androidx.room.Room
import com.sorbos.fitness.data.FitnessDb
import com.sorbos.fitness.data.FitnessRepository
import com.sorbos.fitness.rest.RestTimer

class FitnessApp : Application() {
    val repository: FitnessRepository by lazy {
        FitnessRepository(Room.databaseBuilder(this, FitnessDb::class.java, "fitness.db").build())
    }

    override fun onCreate() {
        super.onCreate()
        RestTimer.createChannel(this)
    }
}
