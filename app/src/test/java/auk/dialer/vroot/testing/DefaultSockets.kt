package auk.dialer.vroot.testing

import java.net.InetAddress
import java.net.Socket
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory

/**
 * The encrypted connections of the tests, named in build.gradle: they follow [SSLContext.setDefault],
 * where Java would keep to whatever was the default at the first connection of all.
 */
class DefaultSockets : SSLSocketFactory() {
    private val now get() = SSLContext.getDefault().socketFactory

    override fun getDefaultCipherSuites(): Array<String> = now.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = now.supportedCipherSuites
    override fun createSocket(): Socket = now.createSocket()
    override fun createSocket(socket: Socket?, host: String?, port: Int, autoClose: Boolean): Socket = now.createSocket(socket, host, port, autoClose)
    override fun createSocket(host: String?, port: Int): Socket = now.createSocket(host, port)
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket = now.createSocket(host, port, localHost, localPort)
    override fun createSocket(host: InetAddress?, port: Int): Socket = now.createSocket(host, port)
    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        now.createSocket(address, port, localAddress, localPort)
}
