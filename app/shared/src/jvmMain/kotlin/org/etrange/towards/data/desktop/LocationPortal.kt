package org.etrange.towards.data.desktop

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

@DBusInterfaceName("org.freedesktop.portal.Location")
interface LocationPortal : DBusInterface {
    @DBusMemberName("CreateSession")
    fun createSession(options: Map<String, Variant<*>>): DBusPath

    @DBusMemberName("Start")
    fun start(
        sessionHandle: DBusPath,
        parentWindow: String,
        options: Map<String, Variant<*>>,
    ): DBusPath

    class LocationUpdated @Throws(DBusException::class) constructor(
        path: String,
        val sessionHandle: DBusPath,
        val location: Map<String, Variant<*>>,
    ) : DBusSignal(path, sessionHandle, location)
}

internal object PortalOptions {
    private const val STREET_ACCURACY = 4L
    private const val DISTANCE_THRESHOLD_METERS = 100L

    fun createSession(sessionToken: String): Map<String, Variant<*>> = mapOf(
        "session_handle_token" to Variant(sessionToken, "s"),
        "distance-threshold" to Variant(UInt32(DISTANCE_THRESHOLD_METERS), "u"),
        "accuracy" to Variant(UInt32(STREET_ACCURACY), "u"),
    )

    fun start(requestToken: String): Map<String, Variant<*>> = mapOf(
        "handle_token" to Variant(requestToken, "s"),
    )

    fun variantDouble(values: Map<String, Variant<*>>?, key: String): Double? =
        (values?.get(key)?.value as? Number)?.toDouble()
}
