package dev.anilbeesetti.nextplayer.core.database

import org.koin.core.annotation.Factory
import org.koin.core.annotation.Module

@Module
class DaoModule {

    @Factory
    fun provideMediumStateDao(db: MediaDatabase) = db.mediumStateDao()

    @Factory
    fun providePlaylistDao(db: MediaDatabase) = db.playlistDao()

    @Factory
    fun provideNetworkIndexDao(db: MediaDatabase) = db.networkIndexDao()

    @Factory
    fun provideCloudHistoryDao(db: MediaDatabase) = db.cloudHistoryDao()

    @Factory
    fun provideOpenListAccountDao(db: MediaDatabase) = db.openListAccountDao()

    @Factory
    fun provideDownloadDao(db: MediaDatabase) = db.downloadDao()
}
