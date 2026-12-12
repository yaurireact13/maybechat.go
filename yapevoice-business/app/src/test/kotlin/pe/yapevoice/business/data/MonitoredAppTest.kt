package pe.yapevoice.business.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.yapevoice.business.data.settings.MonitoredApp

class MonitoredAppTest {
    @Test fun acceptsRealPackageNames() {
        assertTrue(MonitoredApp.isValidPackage("com.bcp.innovacxion.yapeapp"))
        assertTrue(MonitoredApp.isValidPackage("pe.com.interbank.mobilebanking"))
        assertTrue(MonitoredApp.isValidPackage("com.bbva.nxt_peru"))
        assertTrue(MonitoredApp.isValidPackage(" com.ejemplo.caja "))
    }

    @Test fun rejectsInvalidInput() {
        assertFalse(MonitoredApp.isValidPackage(""))
        assertFalse(MonitoredApp.isValidPackage("no es un paquete"))
        assertFalse(MonitoredApp.isValidPackage("solouna"))
        assertFalse(MonitoredApp.isValidPackage("1com.ejemplo"))
        assertFalse(MonitoredApp.isValidPackage("com..ejemplo"))
        assertFalse(MonitoredApp.isValidPackage("com.ejemplo;rm -rf"))
    }
}
