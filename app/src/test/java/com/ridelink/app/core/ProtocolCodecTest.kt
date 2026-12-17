package com.ridelink.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolCodecTest {
    private val samples: List<Message> = listOf(
        Message.Hello(Role.CONTROLLER, "Pixel"),
        Message.Navigate("12.97,77.59", twoWheeler = false),
        Message.StopNavigation,
        Message.Media(MediaAction.NEXT),
        Message.Call(CallAction.ANSWER),
        Message.Dial("+911234567890"),
        Message.MediaState("Title", null, true, "com.spotify.music"),
        Message.MediaState(null, null, false, null),
        Message.CallState(CallStatus.RINGING, "Mom"),
        Message.RideNotification("WhatsApp", "Ravi", "where are you?", 1234L),
        Message.Telemetry(42.5f, 80, true),
        Message.Telemetry(null, null, false),
        Message.Navigate("Fuel", label = "Fuel", category = PlaceCategory.FUEL),
        Message.Navigate("26.85,75.80", label = "Indian Oil, Tonk Rd"),
        Message.NavStatus("active", "Home", "Turn right onto MG Rd.", "RIGHT", 250.0, 4200.5, 610.0),
        Message.NavStatus("idle", null, null, null, null, null, null),
        Message.Ping,
    )

    @Test fun roundTripsEveryMessage() {
        for (m in samples) assertEquals(m, ProtocolCodec.decode(ProtocolCodec.encode(m)))
    }

    @Test fun v1NavigateWithoutNewFieldsStillDecodes() {
        assertEquals(Message.Navigate("Home"), ProtocolCodec.decode("""{"t":"nav","q":"Home","tw":true}""".toByteArray()))
    }

    @Test fun unknownTypeDecodesToNull() {
        assertNull(ProtocolCodec.decode("""{"t":"from_the_future"}""".toByteArray()))
    }

    @Test fun garbageDecodesToNull() {
        assertNull(ProtocolCodec.decode("not json".toByteArray()))
        assertNull(ProtocolCodec.decode("""{"t":"media","a":"DANCE"}""".toByteArray()))
    }
}
