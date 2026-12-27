package tv.own.owntv.device

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceKindTest {
    private val phone = DeviceTraits(
        television = false, touchPanel = true, battery = true, accelerometer = true, car = false, smallestWidthDp = 360,
    )

    private fun auto(traits: DeviceTraits) = deviceKind(traits, DeviceMode.AUTO)

    @Test fun `phone and tablet are told by width`() {
        assertEquals(DeviceKind.PHONE, auto(phone))
        assertEquals(DeviceKind.PHONE, auto(phone.copy(smallestWidthDp = 599)))
        assertEquals(DeviceKind.TABLET, auto(phone.copy(smallestWidthDp = 600)))
    }

    @Test fun `android tv is a tv even with a touch panel`() {
        assertEquals(DeviceKind.TV, auto(phone.copy(television = true)))
    }

    @Test fun `box without tv marks stays a tv`() {
        val box = DeviceTraits(
            television = false, touchPanel = false, battery = false, accelerometer = false, car = false,
            smallestWidthDp = 540,
        )
        assertEquals(DeviceKind.TV, auto(box))
        assertEquals("claims a touch panel", DeviceKind.TV, auto(box.copy(touchPanel = true)))
        assertEquals("claims a battery", DeviceKind.TV, auto(box.copy(battery = true)))
        assertEquals("claims both", DeviceKind.TV, auto(box.copy(touchPanel = true, battery = true)))
    }

    @Test fun `a head unit that says it is a car is for the finger`() {
        val unit = DeviceTraits(
            television = false, touchPanel = true, battery = false, accelerometer = false, car = true,
            smallestWidthDp = 600,
        )
        assertEquals(DeviceKind.TABLET, auto(unit))
        assertEquals("nothing to touch", DeviceKind.TV, auto(unit.copy(touchPanel = false)))
        assertEquals("says it is a television", DeviceKind.TV, auto(unit.copy(television = true)))
        assertEquals("says nothing: the first touch asks", DeviceKind.TV, auto(unit.copy(car = false)))
    }

    @Test fun `the choice in settings wins`() {
        assertEquals(DeviceKind.TV, deviceKind(phone, DeviceMode.TV))
        val tv = phone.copy(television = true, touchPanel = false, smallestWidthDp = 540)
        assertEquals(DeviceKind.PHONE, deviceKind(tv, DeviceMode.PHONE))
        assertEquals(DeviceKind.TABLET, deviceKind(tv.copy(smallestWidthDp = 720), DeviceMode.PHONE))
    }
}
