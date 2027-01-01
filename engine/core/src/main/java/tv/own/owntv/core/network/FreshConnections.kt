package tv.own.owntv.core.network

import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/**
 * The same client with a connection of its own for every request, closed after it: for servers that hang up on a
 * connection kept open without saying so. With no repeats on a failed connection the next request on it would be lost.
 */
fun OkHttpClient.withFreshConnections(): OkHttpClient =
    newBuilder().connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS)).build()
