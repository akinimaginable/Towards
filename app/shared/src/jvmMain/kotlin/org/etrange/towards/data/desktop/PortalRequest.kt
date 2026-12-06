package org.etrange.towards.data.desktop

import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

@DBusInterfaceName("org.freedesktop.portal.Request")
interface PortalRequest : DBusInterface {
    @Suppress("unused")
    @DBusMemberName("Close")
    fun close()

    class Response @Throws(DBusException::class) constructor(
        path: String,
        val response: UInt32,
        results: Map<String, Variant<*>>,
    ) : DBusSignal(path, response, results)
}
