/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.security.net.config.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.net.Uri;
import android.net.http.AndroidHttpClient;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateUtils;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.DynamicConfigDeviceSide;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.params.HttpConnectionParams;
import org.apache.http.params.HttpParams;
import org.junit.AssumptionViolatedException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

public final class TestUtils {

    private TestUtils() {
    }

    private static final String TEST_MODULE_NAME_OPTION = "test-module-name";

    /** Asserts that TLS connections on port 443 to {@code host} succeed */
    public static void assertTlsConnectionSucceeds(String host) throws Exception {
        assertTlsConnectionSucceeds(host, /* port= */ 443);
    }

    /** Asserts that TLS connections to {@code host} on {@code port} succeed */
    public static void assertTlsConnectionSucceeds(String host, int port) throws Exception {
        assertTlsConnectionSucceeds(host, port, DEFAULT_CONNECTION_TIMEOUT);
    }

    /**
     * Asserts that TLS connections to {@code host} on {@code port} succeed.
     *
     * @param timeout timeout in milliseconds for each connection attempt.
     */
    public static void assertTlsConnectionSucceeds(String host, int port, int timeout)
            throws Exception {
        assertSslSocketSucceeds(host, port, timeout);
        assertHttpClientSucceeds(host, port, /* https= */ true, timeout);
        assertUrlConnectionSucceeds(host, port, /* https= */ true, timeout);
    }

    /** Asserts that TLS connections on port 443 to {@code host} fail */
    public static void assertTlsConnectionFails(String host) throws Exception {
        assertTlsConnectionFails(host, /* port= */ 443);
    }

    /** Asserts that TLS connections to {@code host} on {@code port} fail */
    public static void assertTlsConnectionFails(String host, int port) throws Exception {
        assertSslSocketFails(host, port);
        assertHttpClientFails(host, port, /* https= */ true);
        assertUrlConnectionFails(host, port, /* https= */ true);
    }

    /** Asserts that cleartext connections on port 80 to {@code host} succeed */
    public static void assertCleartextConnectionSucceeds(String host) throws Exception {
        assertCleartextConnectionSucceeds(host, /* port= */ 80);
    }

    /** Asserts that cleartext connections to {@code host} on {@code port} succeed */
    public static void assertCleartextConnectionSucceeds(String host, int port) throws Exception {
        assertHttpClientSucceeds(host, port, /* https= */ false);
        assertUrlConnectionSucceeds(host, port, /* https= */ false);
    }

    /** Asserts that cleartext connections on port 80 to {@code host} fail */
    public static void assertCleartextConnectionFails(String host) throws Exception {
        assertCleartextConnectionFails(host, /* port= */ 80);
    }

    /** Asserts that cleartext connections to {@code host} on {@code port} fail */
    public static void assertCleartextConnectionFails(String host, int port) throws Exception {
        assertHttpClientFails(host, port, /* https= */ false);
        assertUrlConnectionFails(host, port, /* https= */ false);
    }

    public static X509TrustManager getDefaultTrustManager() throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance("PKIX");
        tmf.init((KeyStore)null);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager) {
                return (X509TrustManager) tm;
            }
        }
        fail("Unable to find X509TrustManager");
        return null;
    }

    public static List<X509Certificate> loadCertificates(InputStream is) throws Exception {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        ArrayList<X509Certificate> result = new ArrayList<>();
        for (Certificate c : factory.generateCertificates(is)) {
            result.add((X509Certificate) c);
        }
        return result;
    }

    public static String getDynamicConfigValue(String key) throws Exception {
        Bundle instrumentationArgs = InstrumentationRegistry.getArguments();
        String moduleName = instrumentationArgs.getString(TEST_MODULE_NAME_OPTION);
        DynamicConfigDeviceSide config = new DynamicConfigDeviceSide(moduleName);
        return config.getValue(key);
    }

    private static final String HTTP_RESPONSE =
            "HTTP/1.0 200 OK\r\nContent-Type: text/plain\r\nContent-length: 5\r\n\r\nhello";

    /**
     * Starts a fake TCP server using serverSocket on a separate thread. Callers can terminate the
     * server by closing the serverSocket (see {@link ServerSocket.close}).
     */
    public static Thread startMockServer(ServerSocket serverSocket) {
        Runnable serverRunnable =
                new Runnable() {
                    @Override
                    public void run() {
                        while (true) {
                            try {
                                Socket s = serverSocket.accept();
                                s.getOutputStream().write(HTTP_RESPONSE.getBytes());
                                s.getOutputStream().flush();
                                // ensure we send FIN instead of RST by draining input stream
                                // before closing
                                InputStream in = s.getInputStream();
                                while (in.available() > 0) {
                                    if (in.read() == -1) {
                                        break;
                                    }
                                }
                                s.close();
                            } catch (SocketException e) {
                                // If serverSocket has been closed, we will
                                // receive this exception. Consider that the
                                // test is now terminated.
                                return;
                            } catch (IOException e) {
                                // Otherwise, ignore the error. Maybe the
                                // client closed the socket will we were
                                // writing. Let's get ready to serve another
                                // client.
                            }
                        }
                    }
                };
        Thread t = new Thread(serverRunnable);
        t.start();
        return t;
    }

    public static ServerSocket bindCleartextServer() throws IOException {
        ServerSocket serverSocket = new ServerSocket();
        serverSocket.bind(/* SocketAddress= */ null);
        return serverSocket;
    }

    /**
     * Binds a TLS server locally for testing.
     *
     * @param ctx the app context.
     * @param chainResId the resource ID of the certificate chain (PEM file).
     * @param keyResId the private key used to sign the certificates (PKCS8 file).
     */
    public static SSLServerSocket bindTLSServer(Context ctx, int chainResId, int keyResId)
            throws Exception {
        // Load certificate chain.
        X509Certificate[] certs;
        try (InputStream is = ctx.getResources().openRawResource(chainResId)) {
            certs = loadCertificates(is).toArray(new X509Certificate[0]);
        }

        // Load private key for the leaf.
        PrivateKey key;
        try (InputStream is = ctx.getResources().openRawResource(keyResId)) {
            byte[] keyBytes = is.readAllBytes();
            key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
        }

        // Create KeyStore based on the private key/chain.
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null);
        ks.setKeyEntry("name", key, null, certs);

        // Create SSLContext.
        TrustManagerFactory tmf = TrustManagerFactory.getInstance("PKIX");
        tmf.init(ks);
        KeyManagerFactory kmf =
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, null);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);

        SSLServerSocket s = (SSLServerSocket) context.getServerSocketFactory().createServerSocket();
        s.bind(/* SocketAddress= */ null);
        return s;
    }

    private static void assertSslSocketFails(String host, int port) throws Exception {
        assertSslSocketFails(SSLContext.getDefault(), host, port);
    }

    public static void assertSslSocketFails(SSLContext sslContext, String host, int port)
            throws IOException {
        try (SSLSocket s = (SSLSocket) sslContext.getSocketFactory().createSocket(host, port)) {
            s.startHandshake();
            fail("Connection to " + host + ":" + port + " succeeded");
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        } catch (SSLHandshakeException expected) {
        }
    }

    private static void assertSslSocketSucceeds(String host, int port) throws Exception {
        assertSslSocketSucceeds(host, port, DEFAULT_CONNECTION_TIMEOUT);
    }

    private static void assertSslSocketSucceeds(String host, int port, int timeout)
            throws Exception {
        assertSslSocketSucceeds(SSLContext.getDefault(), host, port, timeout);
    }

    public static void assertSslSocketSucceeds(SSLContext sslContext, String host, int port)
            throws IOException {
        assertSslSocketSucceeds(sslContext, host, port, DEFAULT_CONNECTION_TIMEOUT);
    }

    public static void assertSslSocketSucceeds(
            SSLContext sslContext, String host, int port, int timeout) throws IOException {
        try (SSLSocket s = (SSLSocket) sslContext.getSocketFactory().createSocket()) {
            s.connect(new java.net.InetSocketAddress(host, port), timeout);
            s.startHandshake();
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        }
    }

    private static void assertUrlConnectionFails(String host, int port, boolean https)
            throws Exception {
        URL url = new URL((https ? "https://" : "http://") + host + ":" + port);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.connect();
            fail("Connection to " + host + ":" + port + " succeeded");
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        } catch (IOException expected) {
        } finally {
            connection.disconnect();
        }
    }

    private static void assertUrlConnectionSucceeds(String host, int port, boolean https)
            throws Exception {
        assertUrlConnectionSucceeds(host, port, https, DEFAULT_CONNECTION_TIMEOUT);
    }

    private static void assertUrlConnectionSucceeds(
            String host, int port, boolean https, int timeout) throws Exception {
        URL url = new URL((https ? "https://" : "http://") + host + ":" + port);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.connect();
        } catch (FileNotFoundException e) {
            // The server returned a 404 and HttpURLConnection translated this
            // into a FileNotFoundException. This can happen if we hit a
            // transient error. For the purpose of this test, we were able to
            // establish a successful TLS connection, so this is not an issue.
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        } finally {
            connection.disconnect();
        }
    }

    private static void assertHttpClientSucceeds(String host, int port, boolean https)
            throws Exception {
        assertHttpClientSucceeds(host, port, https, DEFAULT_CONNECTION_TIMEOUT);
    }

    private static void assertHttpClientSucceeds(
            String host, int port, boolean https, int timeout) throws Exception {
        URL url = new URL((https ? "https://" : "http://") + host + ":" + port);
        AndroidHttpClient httpClient = AndroidHttpClient.newInstance(null);
        try {
            HttpParams params = httpClient.getParams();
            HttpConnectionParams.setConnectionTimeout(params, timeout);
            HttpConnectionParams.setSoTimeout(params, timeout);
            HttpResponse response = httpClient.execute(new HttpGet(url.toString()));
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        } finally {
            httpClient.close();
        }
    }

    private static void assertHttpClientFails(String host, int port, boolean https)
            throws Exception {
        URL url = new URL((https ? "https://" : "http://") + host + ":" + port);
        AndroidHttpClient httpClient = AndroidHttpClient.newInstance(null);
        try {
            HttpResponse response = httpClient.execute(new HttpGet(url.toString()));
            fail("Connection to " + host + ":" + port + " succeeded");
        } catch (UnknownHostException e) {
            throw new AssumptionViolatedException("Unable to resolve " + host, e);
        } catch (IOException expected) {
        } finally {
            httpClient.close();
        }
    }

    private static final int DEFAULT_CONNECTION_TIMEOUT = (int) (20 * DateUtils.SECOND_IN_MILLIS);
    // 30s to be confidently longer than DownloadManager's internal 20s timeout
    private static final long DOWNLOAD_MANAGER_TIMEOUT = 30 * DateUtils.SECOND_IN_MILLIS;

    /** Asserts that the DownloadManager is able to retrieve the root of a webserver on port 80 */
    public static void assertCleartextDownloadManagerSucceeds(Context ctx, String host)
            throws Exception {
        assertDownloadManagerSucceeds(ctx, host, /* port= */ 80, /* https= */ false);
    }

    /**
     * Asserts that the DownloadManager is able to retrieve the root of a TLS webserver on port 443
     */
    public static void assertTlsDownloadManagerSucceeds(Context ctx, String host) throws Exception {
        assertDownloadManagerSucceeds(ctx, host, /* port= */ 443, /* https= */ true);
    }

    /** Asserts that the DownloadManager is able to retrieve the root of a webserver. */
    public static void assertDownloadManagerSucceeds(
            Context ctx, String host, int port, boolean https) throws Exception {
        Uri destination = Uri.parse((https ? "https://" : "http://") + host + ":" + port);
        DownloadManagerResult result = startDownloadManager(ctx, destination);
        result.assumeNotPendingOrRunning();
        result.assertStatusEquals(DownloadManager.STATUS_SUCCESSFUL);
    }

    /**
     * Asserts that the DownloadManager is not able to retrieve the root of a webserver on port 80
     */
    public static void assertCleartextDownloadManagerFails(Context ctx, String host)
            throws Exception {
        assertDownloadManagerFails(ctx, host, /* port= */ 80, /* https= */ false);
    }

    /**
     * Asserts that the DownloadManager is not able to retrieve the root of a TLS webserver on port
     * 443
     */
    public static void assertTlsDownloadManagerFails(Context ctx, String host) throws Exception {
        assertDownloadManagerFails(ctx, host, /* port= */ 443, /* https= */ true);
    }

    /**
     * Asserts that the DownloadManager is not able to retrieve the root of a webserver.
     *
     * <p>Use this method to detect a failure related to the connection. This is the error returned
     * by DownloadManager when the connection is quickly rejected. Note that for errors in the TLS
     * handshake (e.g., unknown CA), DownloadManager will retry the connection a few times before
     * giving up. In this case, prefer using assertDownloadManagerFailsAsPaused.
     */
    public static void assertDownloadManagerFails(Context ctx, String host, int port, boolean https)
            throws Exception {
        Uri destination = Uri.parse((https ? "https://" : "http://") + host + ":" + port);
        DownloadManagerResult result = startDownloadManager(ctx, destination);
        result.assumeNotPendingOrRunning();
        result.assertStatusEquals(DownloadManager.STATUS_FAILED);
    }

    /**
     * Asserts that the DownloadManager is not able to retrieve the root of a webserver.
     *
     * <p>Only use this method if the connection is expected to fail because of a TLS-related error
     * (e.g., unable to validate the chain of trust). In this case, DownloadManager will retry to
     * connect multiple times before giving up. If the connection is expected to fail early, use
     * assertDownloadManagerFails.
     */
    public static void assertDownloadManagerFailsAsPaused(
            Context ctx, String host, int port, boolean https) throws Exception {
        Uri destination = Uri.parse((https ? "https://" : "http://") + host + ":" + port);
        DownloadManagerResult result = startDownloadManager(ctx, destination);
        result.assumeNotPendingOrRunning();
        result.assertStatusEquals(DownloadManager.STATUS_PAUSED);
    }

    /* Record to capture the result of DownloadManager */
    record DownloadManagerResult(int status, int reason) {

        private static String statusToString(int status) {
            return switch (status) {
                case DownloadManager.STATUS_PENDING -> "STATUS_PENDING";
                case DownloadManager.STATUS_RUNNING -> "STATUS_RUNNING";
                case DownloadManager.STATUS_PAUSED -> "STATUS_PAUSED";
                case DownloadManager.STATUS_SUCCESSFUL -> "STATUS_SUCCESSFUL";
                case DownloadManager.STATUS_FAILED -> "STATUS_FAILED";
                default -> "UNKNOWN (" + String.valueOf(status) + ")";
            };
        }

        private static String reasonToString(int status, int reason) {
            if (status == DownloadManager.STATUS_PAUSED) {
                return switch (reason) {
                    case DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "PAUSED_WAITING_FOR_NETWORK";
                    case DownloadManager.PAUSED_WAITING_TO_RETRY -> "PAUSED_WAITING_TO_RETRY";
                    case DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "PAUSED_QUEUED_FOR_WIFI";
                    case DownloadManager.PAUSED_UNKNOWN -> "PAUSED_UNKNOWN";
                    default -> "UNKNOWN(" + String.valueOf(reason) + ")";
                };
            } else if (status == DownloadManager.STATUS_FAILED) {
                return switch (reason) {
                    case DownloadManager.ERROR_CANNOT_RESUME -> "ERROR_CANNOT_RESUME";
                    case DownloadManager.ERROR_DEVICE_NOT_FOUND -> "ERROR_DEVICE_NOT_FOUND";
                    case DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "ERROR_FILE_ALREADY_EXISTS";
                    case DownloadManager.ERROR_FILE_ERROR -> "ERROR_FILE_ERROR";
                    case DownloadManager.ERROR_HTTP_DATA_ERROR -> "ERROR_HTTP_DATA_ERROR";
                    case DownloadManager.ERROR_INSUFFICIENT_SPACE -> "ERROR_INSUFFICIENT_SPACE";
                    case DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "ERROR_TOO_MANY_REDIRECTS";
                    case DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "ERROR_UNHANDLED_HTTP_CODE";
                    case DownloadManager.ERROR_UNKNOWN -> "ERROR_UNKNOWN";
                    default -> "UNKNOWN(" + String.valueOf(reason) + ")";
                };
            }
            return "UNKNOWN(" + String.valueOf(reason) + ")";
        }

        public void assertStatusEquals(int expected) throws Exception {
            assertEquals(
                    "DownloadManager returned a different status: expected:"
                            + statusToString(expected)
                            + " but was:"
                            + statusToString(this.status)
                            + " reason:"
                            + reasonToString(this.status, this.reason),
                    expected,
                    this.status);
        }

        public void assumeNotPendingOrRunning() throws Exception {
            if (status == DownloadManager.STATUS_RUNNING) {
                throw new AssumptionViolatedException("DownloaderManager is still running");
            }
            if (status == DownloadManager.STATUS_PENDING) {
                throw new AssumptionViolatedException("DownloaderManager is still pending");
            }
        }
    }

    private static DownloadManagerResult startDownloadManager(Context ctx, Uri destination)
            throws Exception {
        DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        DownloadManager dm = ctx.getSystemService(DownloadManager.class);
        try {
            IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            long id = dm.enqueue(new DownloadManager.Request(destination));
            try {
                // Check that the download was successful.
                receiver.waitForDownloadComplete(DOWNLOAD_MANAGER_TIMEOUT, id);
                return readDownloadManagerResult(dm, id);
            } catch (InterruptedException e) {
                // Wrap InterruptedException since otherwise it gets eaten by AndroidTest
                throw new RuntimeException(e);
            } catch (TimeoutException e) {
                return readDownloadManagerResult(dm, id);
            } finally {
                dm.remove(id);
            }
        } finally {
            ctx.unregisterReceiver(receiver);
        }
    }

    private static DownloadManagerResult readDownloadManagerResult(DownloadManager dm, long id)
            throws Exception {
        Cursor cursor = null;
        try {
            cursor = dm.query(new DownloadManager.Query().setFilterById(id));
            assertTrue(cursor.moveToNext());
            int status = cursor.getInt(cursor.getColumnIndex(DownloadManager.COLUMN_STATUS));
            int reason = cursor.getInt(cursor.getColumnIndex(DownloadManager.COLUMN_REASON));
            return new DownloadManagerResult(status, reason);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static final class DownloadCompleteReceiver extends BroadcastReceiver {
        private HashSet<Long> mCompletedDownloads = new HashSet<>();

        @Override
        public void onReceive(Context context, Intent intent) {
            synchronized (mCompletedDownloads) {
                mCompletedDownloads.add(intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1));
                mCompletedDownloads.notifyAll();
            }
        }

        public void waitForDownloadComplete(long timeout, long id)
                throws TimeoutException, InterruptedException {
            long deadline = SystemClock.elapsedRealtime() + timeout;
            do {
                synchronized (mCompletedDownloads) {
                    long millisTillTimeout = deadline - SystemClock.elapsedRealtime();
                    if (millisTillTimeout > 0) {
                        mCompletedDownloads.wait(millisTillTimeout);
                    }
                    if (mCompletedDownloads.contains(id)) {
                        return;
                    }
                }
            } while (SystemClock.elapsedRealtime() < deadline);

            throw new TimeoutException("Timed out waiting for download complete");
        }
    }
}
