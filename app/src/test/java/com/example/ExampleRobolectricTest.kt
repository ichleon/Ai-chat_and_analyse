package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DynamicSqlManager
import com.example.data.local.SaveMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("DataMind", appName)
  }

  @Test
  fun `dynamic sql extracts json columns and evolves schema`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      val manager = DynamicSqlManager(db)
      val inserted1 =
        manager.saveJsonPayload(
          endpointId = 1L,
          tableName = "ep_sensors",
          jsonString = """[{"city":"Berlin","temp":21.5},{"city":"München","temp":19.0}]""",
          jsonRootPath = "",
          saveMode = SaveMode.APPEND,
        )
      assertEquals(2, inserted1)

      // Evolve schema with a new nested field
      val inserted2 =
        manager.saveJsonPayload(
          endpointId = 1L,
          tableName = "ep_sensors",
          jsonString = """{"data":{"city":"Hamburg","temp":17.2,"meta":{"humidity":75}}}""",
          jsonRootPath = "data",
          saveMode = SaveMode.APPEND,
        )
      assertEquals(1, inserted2)

      val tables = manager.listDynamicTables()
      assertEquals(1, tables.size)
      assertEquals(3L, tables.first().rowCount)
      assertTrue(tables.first().columns.any { it.name == "meta_humidity" })

      // Verify inline cell update works
      val rows = manager.getTableData("ep_sensors")
      val pkVal = rows.rows.first().first()
      assertTrue(manager.updateCell("ep_sensors", "_id", pkVal, "temp", "25.0"))

      // Verify readOnly guard blocks DELETE
      val blocked = manager.executeSql("DELETE FROM ep_sensors", readOnly = true)
      assertNotNull(blocked.error)
    } finally {
      db.close()
    }
  }
}
