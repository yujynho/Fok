package com.example.ui

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.NavBarStyle
import com.example.data.local.entity.SettingsEntity
import com.example.data.util.CloudSyncSafetyEngine
import com.example.util.CloudBackupCodec
import com.example.util.DecodedBackupData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavBarStyleTest {

    @Test
    fun navBarStyle_fromId_normalizesCaseAndFallsBackToLiquidGlass() {
        assertEquals(NavBarStyle.LIQUID_GLASS, NavBarStyle.fromId(null))
        assertEquals(NavBarStyle.LIQUID_GLASS, NavBarStyle.fromId(""))
        assertEquals(NavBarStyle.LIQUID_GLASS, NavBarStyle.fromId("UNKNOWN"))
        assertEquals(NavBarStyle.LIQUID_GLASS, NavBarStyle.fromId("liquid_glass"))
        assertEquals(NavBarStyle.MOCHY_FROSTED, NavBarStyle.fromId("MOCHY_FROSTED"))
        assertEquals(NavBarStyle.MOCHY_FROSTED, NavBarStyle.fromId("  mochy_frosted  "))
    }

    @Test
    fun cloudBackupCodec_andSafetyMerge_roundTripMochyStyleAndOmitDefault() {
        val defaultEncoded = CloudBackupCodec.encode(
            links = emptyList(),
            actors = emptyList(),
            studios = emptyList(),
            bookmarkedIds = emptySet(),
            savedCatalogScenes = emptyList(),
            settings = SettingsEntity(navBarStyle = NavBarStyle.LIQUID_GLASS.id),
            compress = false
        )
        assertFalse(defaultEncoded.payload.contains("\"nbs\""))
        val defaultDecoded = CloudBackupCodec.decode(defaultEncoded.payload).getOrThrow()
        assertEquals(NavBarStyle.LIQUID_GLASS.id, defaultDecoded.settings!!.navBarStyle)

        val mochyEncoded = CloudBackupCodec.encode(
            links = emptyList(),
            actors = emptyList(),
            studios = emptyList(),
            bookmarkedIds = emptySet(),
            savedCatalogScenes = emptyList(),
            settings = SettingsEntity(navBarStyle = NavBarStyle.MOCHY_FROSTED.id),
            compress = false
        )
        assertTrue(mochyEncoded.payload.contains("\"nbs\":\"MOCHY_FROSTED\""))
        val mochyDecoded = CloudBackupCodec.decode(mochyEncoded.payload).getOrThrow()
        assertEquals(NavBarStyle.MOCHY_FROSTED.id, mochyDecoded.settings!!.navBarStyle)

        val merged = CloudSyncSafetyEngine.smartMergeBackup(
            local = DecodedBackupData(emptyList(), emptyList(), emptyList(), emptySet(), emptyList(), settings = SettingsEntity()),
            remote = DecodedBackupData(
                emptyList(),
                emptyList(),
                emptyList(),
                emptySet(),
                emptyList(),
                settings = SettingsEntity(navBarStyle = "mochy_frosted")
            ),
            preferCloudSettingsWhenLocalUnchanged = true
        ).mergedData.settings!!
        assertEquals(NavBarStyle.MOCHY_FROSTED.id, merged.navBarStyle)

        val fallbackMerged = CloudSyncSafetyEngine.smartMergeBackup(
            local = DecodedBackupData(emptyList(), emptyList(), emptyList(), emptySet(), emptyList(), settings = SettingsEntity()),
            remote = DecodedBackupData(
                emptyList(),
                emptyList(),
                emptyList(),
                emptySet(),
                emptyList(),
                settings = SettingsEntity(navBarStyle = "LEGACY_REMOVED_BAR")
            ),
            preferCloudSettingsWhenLocalUnchanged = true
        ).mergedData.settings!!
        assertEquals(NavBarStyle.LIQUID_GLASS.id, fallbackMerged.navBarStyle)
    }

    @Test
    fun migration49To50_addsNavBarStyleWithLiquidGlassDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(49) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE app_settings (id INTEGER NOT NULL PRIMARY KEY, currentTheme TEXT NOT NULL DEFAULT 'Dark')")
                    db.execSQL("INSERT INTO app_settings (id, currentTheme) VALUES (1, 'Dark')")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        try {
            AppDatabase.MIGRATION_49_50.migrate(db)
            db.query("SELECT navBarStyle FROM app_settings WHERE id = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(NavBarStyle.LIQUID_GLASS.id, cursor.getString(0))
            }
        } finally {
            db.close()
            helper.close()
        }
    }
}
