package com.sorbos.fitness.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity
data class PlanVersion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val json: String,
    val name: String,
    /** IMPORT or APP_EDIT. */
    val source: String,
    val createdAt: Long,
    val active: Boolean,
)

@Entity
data class ExerciseState(
    @PrimaryKey val exerciseId: String,
    val workingWeightKg: Double,
    val misses: Int,
    val updatedAt: Long,
)

@Entity
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planVersionId: Long,
    val workoutId: String,
    val workoutName: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
)

@Entity(indices = [Index("sessionId"), Index("exerciseId")])
data class SetLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
    val rir: Int,
    val loggedAt: Long,
    /** Logged at a weight other than the working weight ("today only"). */
    val dayOverride: Boolean,
)

/** Single row (id = 0) of app-wide state that must survive process death. */
@Entity
data class AppState(
    @PrimaryKey val id: Int = 0,
    val nextWorkoutId: String? = null,
    val restEndsAt: Long? = null,
    val restTotalSec: Int? = null,
    val restLabel: String? = null,
)

/** One weigh-in per day; [date] is ISO yyyy-MM-dd in the phone's time zone. */
@Entity
data class BodyWeight(
    @PrimaryKey val date: String,
    val kg: Double,
    val loggedAt: Long,
)

/** Single row (id = 0): what the context export tells Claude about the user. */
@Entity
data class Profile(
    @PrimaryKey val id: Int = 0,
    val ageYears: Int? = null,
    val heightCm: Int? = null,
    val goalKg: Double? = null,
    val targetRateKgPerWeek: Double? = 0.5,
)

data class FinishedSet(
    @Embedded val set: SetLog,
    val finishedAt: Long,
)

data class SessionSummary(
    @Embedded val session: Session,
    val setCount: Int,
)

@Dao
interface FitnessDao {
    @Query("SELECT * FROM PlanVersion WHERE active = 1 ORDER BY id DESC LIMIT 1")
    fun activePlan(): Flow<PlanVersion?>

    @Query("SELECT * FROM PlanVersion WHERE active = 1 ORDER BY id DESC LIMIT 1")
    suspend fun activePlanOnce(): PlanVersion?

    @Query("UPDATE PlanVersion SET active = 0")
    suspend fun deactivatePlans()

    @Insert
    suspend fun insertPlan(plan: PlanVersion): Long

    @Query("SELECT * FROM ExerciseState")
    fun exerciseStates(): Flow<List<ExerciseState>>

    @Query("SELECT * FROM ExerciseState")
    suspend fun exerciseStatesOnce(): List<ExerciseState>

    @Query("SELECT * FROM ExerciseState WHERE exerciseId = :id")
    suspend fun exerciseState(id: String): ExerciseState?

    @Upsert
    suspend fun upsertState(state: ExerciseState)

    @Query("SELECT * FROM Session WHERE finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun openSession(): Flow<Session?>

    @Query("SELECT * FROM Session WHERE finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun openSessionOnce(): Session?

    @Query("SELECT * FROM Session WHERE finishedAt IS NOT NULL ORDER BY finishedAt DESC LIMIT 1")
    fun lastFinishedSession(): Flow<Session?>

    @Insert
    suspend fun insertSession(session: Session): Long

    @Query("UPDATE Session SET finishedAt = :at WHERE id = :id")
    suspend fun finishSession(id: Long, at: Long)

    @Query("DELETE FROM Session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("SELECT * FROM SetLog WHERE sessionId = :sessionId ORDER BY exerciseId, setIndex")
    fun setsForSession(sessionId: Long): Flow<List<SetLog>>

    @Query("SELECT * FROM SetLog WHERE sessionId = :sessionId ORDER BY exerciseId, setIndex")
    suspend fun setsForSessionOnce(sessionId: Long): List<SetLog>

    /** For each exercise, the sets from the most recent finished session that included it. */
    @Query(
        """
        SELECT s.* FROM SetLog s
        JOIN (
            SELECT s2.exerciseId AS ex, MAX(se.finishedAt) AS fin
            FROM SetLog s2 JOIN Session se ON se.id = s2.sessionId
            WHERE se.finishedAt IS NOT NULL
            GROUP BY s2.exerciseId
        ) latest ON latest.ex = s.exerciseId
        JOIN Session se ON se.id = s.sessionId AND se.finishedAt = latest.fin
        ORDER BY s.exerciseId, s.setIndex
        """
    )
    fun previousSets(): Flow<List<SetLog>>

    @Insert
    suspend fun insertSet(set: SetLog): Long

    @Query("DELETE FROM SetLog WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("DELETE FROM SetLog WHERE sessionId = :sessionId")
    suspend fun deleteSetsForSession(sessionId: Long)

    @Query("SELECT * FROM PlanVersion ORDER BY id DESC")
    fun planVersions(): Flow<List<PlanVersion>>

    @Query("SELECT * FROM PlanVersion WHERE id = :id")
    suspend fun planVersion(id: Long): PlanVersion?

    @Query("UPDATE PlanVersion SET active = (id = :id)")
    suspend fun activatePlan(id: Long)

    @Query(
        """
        SELECT s.*, (SELECT COUNT(*) FROM SetLog l WHERE l.sessionId = s.id) AS setCount
        FROM Session s WHERE s.finishedAt IS NOT NULL ORDER BY s.finishedAt DESC
        """
    )
    fun finishedSessions(): Flow<List<SessionSummary>>

    @Query("SELECT * FROM Session WHERE finishedAt IS NOT NULL AND finishedAt >= :since ORDER BY finishedAt")
    suspend fun finishedSessionsSince(since: Long): List<Session>

    @Query("SELECT * FROM Session WHERE id = :id")
    fun session(id: Long): Flow<Session?>

    @Update
    suspend fun updateSet(set: SetLog)

    @Query(
        "SELECT SetLog.*, Session.finishedAt AS finishedAt FROM SetLog " +
            "JOIN Session ON Session.id = SetLog.sessionId " +
            "WHERE Session.finishedAt IS NOT NULL ORDER BY Session.finishedAt, SetLog.setIndex",
    )
    fun finishedSets(): Flow<List<FinishedSet>>

    @Query("SELECT * FROM BodyWeight ORDER BY date")
    fun bodyWeights(): Flow<List<BodyWeight>>

    @Query("SELECT * FROM BodyWeight ORDER BY date")
    suspend fun bodyWeightsOnce(): List<BodyWeight>

    @Upsert
    suspend fun upsertBodyWeight(entry: BodyWeight)

    @Query("DELETE FROM BodyWeight WHERE date = :date")
    suspend fun deleteBodyWeight(date: String)

    @Query("SELECT * FROM Profile WHERE id = 0")
    fun profile(): Flow<Profile?>

    @Query("SELECT * FROM Profile WHERE id = 0")
    suspend fun profileOnce(): Profile?

    @Upsert
    suspend fun upsertProfile(profile: Profile)

    @Query("SELECT * FROM AppState WHERE id = 0")
    fun appState(): Flow<AppState?>

    @Query("SELECT * FROM AppState WHERE id = 0")
    suspend fun appStateOnce(): AppState?

    @Upsert
    suspend fun upsertAppState(state: AppState)
}

@Database(
    entities = [
        PlanVersion::class, ExerciseState::class, Session::class, SetLog::class, AppState::class,
        BodyWeight::class, Profile::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class FitnessDb : RoomDatabase() {
    abstract fun dao(): FitnessDao
}
