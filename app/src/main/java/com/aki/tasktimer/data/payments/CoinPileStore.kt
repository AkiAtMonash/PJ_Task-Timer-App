package com.aki.tasktimer.data.payments

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aki.tasktimer.domain.PileSnapshot
import kotlinx.coroutines.flow.first

private val Context.coinPileDataStore: DataStore<Preferences> by preferencesDataStore(name = "coin_pile")

/**
 * 降り終わった小銭の山の置き場。どのタスクの山かも一緒に控える。
 * 同じタスクの間は（画面を回しても、ほかのアプリから戻っても、アプリが落ちても）物理を動かさず、これを描くだけにする。
 * 新しいタスクを始めたら、山は月初からもう一度降らせる。
 */
class CoinPileStore(context: Context) {
    private val store = context.applicationContext.coinPileDataStore

    suspend fun load(): PileSnapshot? = store.data.first()[KEY]?.let { PileSnapshot.decode(it) }

    suspend fun save(snapshot: PileSnapshot) {
        store.edit { it[KEY] = snapshot.encode() }
    }

    private companion object {
        val KEY = stringPreferencesKey("snapshot")
    }
}
