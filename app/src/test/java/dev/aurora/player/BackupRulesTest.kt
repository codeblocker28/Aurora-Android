package dev.aurora.player

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
class BackupRulesTest {
    private fun diagnosticExclusions(name: String): Int {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = context.resources.getIdentifier(name, "xml", context.packageName)
        val parser = context.resources.getXml(id)
        var count = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "exclude" &&
                parser.getAttributeValue(null, "domain") == "sharedpref" &&
                parser.getAttributeValue(null, "path") == "lifecycle_diagnostics.xml") count++
        }
        parser.close()
        return count
    }

    @Test fun lifecycleDiagnosticsAreExcludedFromBothBackupPolicies() {
        assertEquals(1, diagnosticExclusions("backup_rules"))
        assertEquals(2, diagnosticExclusions("data_extraction_rules"))
    }
}
