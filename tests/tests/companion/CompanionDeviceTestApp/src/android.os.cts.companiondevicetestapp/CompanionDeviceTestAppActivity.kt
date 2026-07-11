/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.os.cts.companiondevicetestapp

import android.Manifest.permission.CALL_PHONE
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanResult
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.AssociationRequest.DEVICE_PROFILE_FITNESS_TRACKER
import android.companion.AssociationRequest.DEVICE_PROFILE_GLASSES
import android.companion.AssociationRequest.DEVICE_PROFILE_MEDICAL
import android.companion.AssociationRequest.DEVICE_PROFILE_WATCH
import android.companion.AssociationRequest.PERMISSION_GROUP_NEARBY
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.cts.companiondevicetestapp.R
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.Process
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.Locale
import java.util.regex.Pattern

private const val TAG = "CompanionDeviceTestApp"

class CompanionDeviceTestAppActivity : Activity() {

    val associationStatus by lazy { findViewById<TextView>(R.id.associationStatus) }
    val permissionStatus by lazy { findViewById<TextView>(R.id.permissionStatus) }
    val notificationsStatus by lazy { findViewById<TextView>(R.id.notificationsStatus) }
    val bypassStatus by lazy { findViewById<TextView>(R.id.bypassStatus) }
    val associateNumber by lazy { findViewById<TextView>(R.id.associateNumber) }
    val associationListRadioGroup by lazy {
        findViewById<RadioGroup>(R.id.associationListRadioGroup)
    }

    val nameFilter by lazy { findViewById<EditText>(R.id.nameFilter) }
    val singleCheckbox by lazy { findViewById<CheckBox>(R.id.singleCheckbox) }
    val watchCheckbox by lazy { findViewById<CheckBox>(R.id.watchCheckbox) }
    val fitnessCheckbox by lazy { findViewById<CheckBox>(R.id.fitnessCheckbox) }
    val glassesCheckbox by lazy { findViewById<CheckBox>(R.id.glassesCheckbox) }
    val medicalCheckbox by lazy { findViewById<CheckBox>(R.id.medicalCheckbox) }
    val nearbyCheckbox by lazy { findViewById<CheckBox>(R.id.nearbyCheckbox) }
    val aiAgentCheckbox by lazy { findViewById<CheckBox>(R.id.aiAgentCheckbox) }

    val transportTypeSpinner by lazy { findViewById<Spinner>(R.id.transportTypeSpinner) }

    val cdm: CompanionDeviceManager by lazy {
        getSystemService(CompanionDeviceManager::class.java)!!
    }
    val bt: BluetoothAdapter by lazy { getSystemService(BluetoothManager::class.java)!!.adapter }

    var device: BluetoothDevice? = null

    private var clientSocket: BluetoothSocket? = null
    private var activeServerSocket: BluetoothSocket? = null
    private var serverThread: BluetoothServerThread? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    // This map will store the timestamp locally when an association happens.
    private val associationTimeMap = mutableMapOf<String, Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main_activity)

        findViewById<Button>(R.id.refreshButton).setOnClickListener { refresh() }

        data class TransportType(val name: String, val value: Int) {
            override fun toString(): String = name
        }

        val transportTypes =
            arrayOf(
                TransportType("Default", 0),
                TransportType("Raw", 1),
                TransportType("Secure", 2),
            )
        val adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, transportTypes)
        transportTypeSpinner.adapter = adapter
        transportTypeSpinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    try {
                        val transportType = (parent?.getItemAtPosition(position) as TransportType)
                        cdm.overrideTransportType(transportType.value)
                        Log.i(TAG, "Transport type overridden to $transportType")
                        cdm.myAssociations.forEach { associationInfo ->
                            cdm.detachSystemDataTransport(associationInfo.id)
                        }
                    } catch (e: Exception) {
                        toast("Failed to override transport type: ${e.message}")
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }

        findViewById<Button>(R.id.associateButton).setOnClickListener {
            associate {
                if (singleCheckbox.isChecked) {
                    setSingleDevice(true)
                }
                if (watchCheckbox.isChecked) {
                    setDeviceProfile(DEVICE_PROFILE_WATCH)
                }
                if (fitnessCheckbox.isChecked) {
                    setDeviceProfile(DEVICE_PROFILE_FITNESS_TRACKER)
                }
                if (glassesCheckbox.isChecked) {
                    setDeviceProfile(DEVICE_PROFILE_GLASSES)
                }
                if (medicalCheckbox.isChecked) {
                    setDeviceProfile(DEVICE_PROFILE_MEDICAL)
                }
                if (nearbyCheckbox.isChecked) {
                    setExtraPermissions(setOf(PERMISSION_GROUP_NEARBY))
                }
                if (aiAgentCheckbox.isChecked) {
                    setRemoteAiAgentSupported(true)
                }
                addDeviceFilter(
                    BluetoothDeviceFilter.Builder()
                        .apply {
                            if (!nameFilter.text.isEmpty()) {
                                setNamePattern(Pattern.compile(".*${nameFilter.text}.*"))
                            }
                        }
                        .build()
                )
            }
        }

        findViewById<Button>(R.id.requestNotificationsButton).setOnClickListener {
            cdm.requestNotificationAccess(ComponentName(this, NotificationListener::class.java))
        }

        findViewById<Button>(R.id.disassociateButton).setOnClickListener {
            val selectedId = associationListRadioGroup.checkedRadioButtonId
            if (selectedId == -1) {
                // No device selected
                toast("need to select a device")
            } else {
                val selectedRadioButton =
                    associationListRadioGroup.findViewById<RadioButton>(selectedId)
                // Get the MAC address stored in the tag
                val macAddressToDisassociate = selectedRadioButton.tag as String

                if (macAddressToDisassociate != "Unknown Address") {
                    toast("Disassociating $macAddressToDisassociate")
                    cdm.disassociate(macAddressToDisassociate)
                    val key = macAddressToDisassociate.uppercase(Locale.getDefault())
                    associationTimeMap.remove(key)
                    // Refresh the list after a short delay to reflect the change
                    mainHandler.postDelayed({ refresh() }, 500)
                } else {
                    toast("Cannot disassociate device with unknown address")
                }
            }
        }

        findViewById<Button>(R.id.registerPresenceListenerButton).setOnClickListener {
            cdm.associations.forEach { address ->
                toast("startObservingDevicePresence $address")
                cdm.startObservingDevicePresence(address)
            }
        }

        findViewById<Button>(R.id.requestPermissionTransferButton).setOnClickListener {
            cdm.myAssociations.firstNotNullOf { associationInfo ->
                val associationId = associationInfo.id
                toast("requestSystemDataTransfer $associationId")
                val intentSender = cdm.buildPermissionTransferUserConsentIntent(associationId)
                if (intentSender != null) {
                    startIntentSender(intentSender, null, 0, 0, 0)
                }
            }
        }

        findViewById<Button>(R.id.startAdvertisingButton).setOnClickListener {
            startActivityForResult(
                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE),
                REQUEST_CODE_DISCOVERABLE,
            )
        }

        findViewById<Button>(R.id.connectAndAttachButton).setOnClickListener { connectAndAttach() }

        findViewById<Button>(R.id.detachTransportButton).setOnClickListener { detachTransport() }

        findViewById<Button>(R.id.beginPermissionsSyncButton).setOnClickListener { startPermSync() }

        findViewById<Button>(R.id.requestTrustPairingButton).setOnClickListener {
            cdm.myAssociations.firstNotNullOfOrNull { associationInfo ->
                val associationId = associationInfo.id
                toast("requestDeviceTrustPairing $associationId")
                cdm.requestDeviceTrustPairing(
                    associationId,
                    null,
                    intArrayOf(
                        CompanionDeviceManager.TRUST_TYPE_SCREEN_AUTOMATION,
                        CompanionDeviceManager.TRUST_TYPE_PROACTIVE_ASSISTANCE,
                        CompanionDeviceManager.TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION,
                    ),
                    mainExecutor,
                    object : CompanionDeviceManager.TrustPairingCallback() {
                        override fun onTrustPairingPending(intentSender: IntentSender) {
                            toast("Launching trust pairing dialog")
                            startIntentSender(intentSender, null, 0, 0, 0)
                        }

                        override fun onTrustPairingCanceledFromRemote(
                            association: AssociationInfo,
                            cancelIntentSender: IntentSender,
                        ) {
                            toast("Trust pairing canceled from remote")
                            try {
                                startIntentSender(cancelIntentSender, null, 0, 0, 0)
                            } catch (e: Exception) {
                                toast("Failed to launch trust pairing cancel: ${e.message}")
                            }
                        }

                        override fun onDeviceTrusted(association: AssociationInfo) {
                            toast("Device trusted!")
                        }

                        override fun onFailure(errorCode: Int) {
                            toast("Trust pairing failed: $errorCode")
                        }
                    },
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun associate(initReq: AssociationRequest.Builder.() -> Unit) {
        cdm.associate(
            AssociationRequest.Builder().apply { initReq() }.build(),
            object : CompanionDeviceManager.Callback() {
                override fun onFailure(error: CharSequence?) {
                    toast("error: $error")
                }

                override fun onDeviceFound(chooserLauncher: IntentSender) {
                    toast("launching $chooserLauncher")
                    chooserLauncher.let {
                        startIntentSenderForResult(it, REQUEST_CODE_CDM, null, 0, 0, 0)
                    }
                }
            },
            mainHandler,
        )
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CODE_CDM) {
            device = getDevice(data)

            if (resultCode == Activity.RESULT_OK) {
                device?.address?.let { macAddress ->
                    val key = macAddress.uppercase(Locale.getDefault())
                    associationTimeMap[key] = System.currentTimeMillis()
                }
                // Post-delay to give the system time to update the associations list
                mainHandler.postDelayed({ refresh() }, 500)
            }
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun getDevice(data: Intent?): BluetoothDevice? {
        val rawDevice = data?.getParcelableExtra<Parcelable?>(CompanionDeviceManager.EXTRA_DEVICE)
        return when (rawDevice) {
            is BluetoothDevice -> rawDevice
            is ScanResult -> rawDevice.device
            else -> null
        }
    }

    override fun onStart() {
        super.onStart()

        serverThread = BluetoothServerThread()
        if (
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            serverThread?.start()
        } else {
            requestPermissions(
                arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT),
                REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onStop() {
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        serverThread?.shutdown()
        serverThread = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                serverThread?.start()
            }
        }
    }

    private fun connectAndAttach() {
        val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
        if (associationInfo == null || associationInfo.deviceMacAddress == null) {
            toast("No valid association to connect")
            return
        }
        val macAddress =
            associationInfo.deviceMacAddress!!.toString().uppercase(Locale.getDefault())
        val clientDevice = bt.getRemoteDevice(macAddress)
        toast("Connecting to $macAddress...")
        try {
            val socket = clientDevice.createRfcommSocketToServiceRecord(SERVICE_UUID)
            socket.connect()
            clientSocket = socket
            Log.v(TAG, "Attaching client socket $socket")
            cdm.attachSystemDataTransport(
                associationInfo.id,
                socket.inputStream,
                socket.outputStream,
            )
            Log.i(
                TAG,
                "Socket connected and attached on client for association ${associationInfo.id}",
            )
        } catch (e: IOException) {
            Log.e(TAG, "Failed to connect rfcomm socket", e)
            toast("Failed to connect rfcomm socket: ${e.message}")
        }
    }

    private fun detachTransport() {
        val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
        if (associationInfo == null) {
            toast("No association found")
            return
        }
        try {
            cdm.myAssociations.forEach { assoc ->
                cdm.detachSystemDataTransport(assoc.id)
            }
            clientSocket?.close()
            clientSocket = null
            toast("Transport detached")
            Log.i(TAG, "Transport detached for association ${associationInfo.id}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to detach transport", e)
            toast("Failed to detach transport: ${e.message}")
        }
    }

    private fun startPermSync() {
        val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
        if (associationInfo == null) {
            toast("No association found")
            return
        }
        val assocId = associationInfo.id
        cdm.startSystemDataTransfer(
            assocId,
            mainExecutor,
            object : android.os.OutcomeReceiver<Void, android.companion.CompanionException> {
                override fun onResult(result: Void?) {
                    Log.v(TAG, "Success!")
                    toast("Permission sync: Success")
                }

                override fun onError(error: android.companion.CompanionException) {
                    Log.v(TAG, "Failure!", error)
                    toast("Permission sync: Failed - ${error.message}")
                    mainHandler.postDelayed(
                        {
                            try {
                                cdm.detachSystemDataTransport(assocId)
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to detach after error", e)
                            }
                        },
                        3000,
                    )
                }
            },
        )
    }

    private inner class BluetoothServerThread : Thread() {
        private var serverSocket: BluetoothServerSocket? = null

        override fun run() {
            try {
                Log.v(TAG, "Listening for remote connections...")
                serverSocket = bt.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                while (true) {
                    val socket = serverSocket?.accept() ?: break
                    activeServerSocket = socket
                    Log.v(TAG, "Attaching server socket $socket")
                    val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                    if (associationInfo != null) {
                        cdm.attachSystemDataTransport(
                            associationInfo.id,
                            socket.inputStream,
                            socket.outputStream,
                        )
                        Log.i(
                            TAG,
                            "Socket connected and attached on server for " +
                                "association ${associationInfo.id}",
                        )
                    }
                }
            } catch (e: IOException) {
                Log.v(TAG, "Server thread closed or failed: ${e.message}")
            }
        }

        fun shutdown() {
            try {
                serverSocket?.close()
                activeServerSocket?.close()
                activeServerSocket = null
                clientSocket?.close()
                clientSocket = null
                val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                if (associationInfo != null) {
                    cdm.detachSystemDataTransport(associationInfo.id)
                }
            } catch (e: IOException) {
                Log.v(TAG, "Error shutting down server socket: ${e.message}")
            }
        }
    }

    private fun refresh() {
        associationStatus.text = "Have associations: ${cdm.associations.isNotEmpty()}"

        permissionStatus.text =
            "Phone granted: ${
            checkPermission(CALL_PHONE, Process.myPid(), Process.myUid()) ==
                    PackageManager.PERMISSION_GRANTED}"

        mainHandler.postDelayed(
            {
                notificationsStatus.text =
                    "Notifications granted: ${
                if (cdm.associations.isEmpty()) {
                    false
                } else {
                    try {
                        cdm.hasNotificationAccess(
                                ComponentName.createRelative(
                                        this, NotificationListener::class.java.name,))
                    } catch (e: Exception) {
                        toast("" + e.message)
                        false
                    }
                }
            }"
            },
            1000,
        )

        associateNumber.text =
            "Association Number: ${
            cdm.associations.size
        }"

        // Store the currently checked MAC address to re-check it if it still exists
        val currentCheckedId = associationListRadioGroup.checkedRadioButtonId
        var currentCheckedMac: String? = null
        if (currentCheckedId != -1) {
            currentCheckedMac =
                associationListRadioGroup.findViewById<RadioButton>(currentCheckedId)?.tag
                    as? String
        }

        associationListRadioGroup.removeAllViews()
        var newCheckedId = -1

        cdm.myAssociations.forEachIndexed { index, associationInfo ->
            val macAddress = associationInfo.deviceMacAddress?.toString() ?: "Unknown Address"
            val displayName = associationInfo.displayName ?: "Unknown Name"

            val profileString =
                when (associationInfo.deviceProfile) {
                    DEVICE_PROFILE_WATCH -> "Watch"
                    DEVICE_PROFILE_GLASSES -> "Glasses"
                    DEVICE_PROFILE_MEDICAL -> "Medical"
                    null -> "Non-Profile Device"
                    else -> associationInfo.deviceProfile
                }

            val key = macAddress.uppercase(Locale.getDefault())
            val timestampMillis = associationTimeMap[key]

            val timeString =
                if (timestampMillis != null && timestampMillis > 0) {
                    DateFormat.format("yyyy-MM-dd HH:mm:ss", timestampMillis).toString()
                } else {
                    "Unknown Time (Not in this app session)"
                }

            val radioButton =
                RadioButton(this).apply {
                    text = "$displayName ($macAddress) - [$profileString] - [$timeString]"
                    tag = macAddress
                    id = index
                }
            associationListRadioGroup.addView(radioButton)

            if (macAddress == currentCheckedMac) {
                newCheckedId = radioButton.id
            }
        }

        if (newCheckedId != -1) {
            associationListRadioGroup.check(newCheckedId)
        }
    }

    companion object {
        const val REQUEST_CODE_CDM = 1
        const val REQUEST_CODE_DISCOVERABLE = 100
        const val REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION = 103

        const val SERVICE_NAME = "CDMPermissionsSyncBluetoothSecure"
        val SERVICE_UUID: java.util.UUID =
            java.util.UUID.fromString("7606c653-6dc3-4a61-9870-07652896cc1c")
    }
}

fun Context.toast(msg: String) {
    Log.i(TAG, "toast: $msg")
    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
