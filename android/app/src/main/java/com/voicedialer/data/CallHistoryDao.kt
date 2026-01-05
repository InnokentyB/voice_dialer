package com.voicedialer.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CallHistoryDao {
    @Query("SELECT * FROM call_records ORDER BY timestamp DESC")
    fun getAllCalls(): Flow<List<CallRecord>>

    @Insert
    suspend fun insertCall(callRecord: CallRecord)

    @Delete
    suspend fun deleteCall(callRecord: CallRecord)

    @Query("DELETE FROM call_records")
    suspend fun clearHistory()
}
