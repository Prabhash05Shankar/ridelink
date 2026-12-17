package com.ridelink.app.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RideHubTest {
    private val sent = mutableListOf<Message>()
    private val navCalls = mutableListOf<String>()
    private val mediaCalls = mutableListOf<MediaAction>()

    @Before fun setUp() {
        RideHub.reset()
        RideHub.transport = Transport { sent += it }
        RideHub.navPort = object : NavPort {
            override fun navigate(cmd: Message.Navigate) { navCalls += cmd.query }
            override fun stop() { navCalls += "<stop>" }
        }
        RideHub.mediaPort = MediaPort { mediaCalls += it }
    }

    @After fun tearDown() = RideHub.reset()

    private fun connect() = RideHub.setLinkState(LinkState.Connected("peer", null))

    @Test fun soloExecutesEverythingLocally() {
        RideHub.setRole(Role.SOLO)
        RideHub.dispatch(Message.Navigate("Home"))
        RideHub.dispatch(Message.Media(MediaAction.NEXT))
        assertEquals(listOf("Home"), navCalls)
        assertEquals(listOf(MediaAction.NEXT), mediaCalls)
        assertTrue(sent.isEmpty())
    }

    @Test fun controllerSendsNavigationToDisplay() {
        RideHub.setRole(Role.CONTROLLER); connect()
        RideHub.dispatch(Message.Navigate("Office"))
        assertEquals(listOf<Message>(Message.Navigate("Office")), sent)
        assertTrue(navCalls.isEmpty())
        assertEquals("Office", RideHub.destination.value)
    }

    @Test fun controllerKeepsMediaLocal() {
        RideHub.setRole(Role.CONTROLLER); connect()
        RideHub.dispatch(Message.Media(MediaAction.PAUSE))
        assertEquals(listOf(MediaAction.PAUSE), mediaCalls)
        assertTrue(sent.isEmpty())
    }

    @Test fun displaySendsMediaToController() {
        RideHub.setRole(Role.DISPLAY); connect()
        RideHub.dispatch(Message.Media(MediaAction.TOGGLE))
        assertEquals(listOf<Message>(Message.Media(MediaAction.TOGGLE)), sent)
        assertTrue(mediaCalls.isEmpty())
    }

    @Test fun fallsBackToLocalWhenPeerDisconnected() {
        RideHub.setRole(Role.CONTROLLER)
        RideHub.dispatch(Message.Navigate("Fuel"))
        assertEquals(listOf("Fuel"), navCalls)
        assertTrue(sent.isEmpty())
    }

    @Test fun peerCommandsExecuteAndStateIsStored() {
        RideHub.setRole(Role.DISPLAY); connect()
        RideHub.onPeerMessage(Message.Navigate("Goa"))
        RideHub.onPeerMessage(Message.MediaState("Song", "Artist", true, "spotify"))
        assertEquals(listOf("Goa"), navCalls)
        assertEquals("Song", RideHub.media.value?.title)
    }

    @Test fun navStateIsMirroredToPeerAndStoredOnController() {
        RideHub.setRole(Role.SOLO); connect()
        RideHub.onLocalNavState(NavState.Error("no route"))
        assertEquals("error", (sent.last() as Message.NavStatus).state)
        RideHub.reset(); RideHub.setRole(Role.CONTROLLER)
        RideHub.onPeerMessage(Message.NavStatus("active", "Home", "Turn left", "LEFT", 120.0, 3000.0, 400.0))
        assertEquals("Turn left", RideHub.peerNav.value?.instruction)
    }

    @Test fun notificationsAreCappedNewestFirst() {
        repeat(RideHub.MAX_NOTIFICATIONS + 5) {
            RideHub.onLocalNotification(Message.RideNotification("app", "t$it", "x", it.toLong()))
        }
        val list = RideHub.notifications.value
        assertEquals(RideHub.MAX_NOTIFICATIONS, list.size)
        assertEquals("t${RideHub.MAX_NOTIFICATIONS + 4}", list.first().title)
    }
}
