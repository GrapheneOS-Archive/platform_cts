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
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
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
import android.companion.DeviceId
import android.companion.OutOfBandPairingRequest
import android.companion.cts.companiondevicetestapp.R
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.MacAddress
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.ParcelUuid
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
import java.nio.ByteBuffer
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

    private var bleClientSocket: BluetoothSocket? = null
    private var bleActiveServerSocket: BluetoothSocket? = null
    private var bleServerThread: BluetoothServerThread? = null

    private var rfcommClientSocket: BluetoothSocket? = null
    private var rfcommActiveServerSocket: BluetoothSocket? = null
    private var rfcommServerThread: RfcommServerThread? = null
    @Volatile private var activeL2capPsm: Int = -1
    private var activeAdvertiseCallback: AdvertiseCallback? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    // This map will store the timestamp locally when an association happens.
    private val associationTimeMap = mutableMapOf<String, Long>()

    private val bondStateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == BluetoothDevice.ACTION_BOND_STATE_CHANGED) {
                    val device =
                        intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    val bondState =
                        intent.getIntExtra(
                            BluetoothDevice.EXTRA_BOND_STATE,
                            BluetoothDevice.ERROR,
                        )
                    val prevBondState =
                        intent.getIntExtra(
                            BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE,
                            BluetoothDevice.ERROR,
                        )
                    Log.i(
                        TAG,
                        "ACTION_BOND_STATE_CHANGED: device=$device, bondState=$bondState, prevBondState=$prevBondState",
                    )
                    if (bondState == BluetoothDevice.BOND_BONDED) {
                        toast("Device bonded! (${device?.name ?: device?.address})")
                    }
                    refresh()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main_activity)
        registerReceiver(
            bondStateReceiver,
            IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
        )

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

        findViewById<Button>(R.id.startBleAdvertisingButton).setOnClickListener {
            if (
                checkSelfPermission(android.Manifest.permission.BLUETOOTH_ADVERTISE) !=
                    PackageManager.PERMISSION_GRANTED
            ) {
                toast("Requesting BLUETOOTH_ADVERTISE permission...")
                requestPermissions(
                    arrayOf(
                        android.Manifest.permission.BLUETOOTH_ADVERTISE,
                        android.Manifest.permission.BLUETOOTH_CONNECT,
                    ),
                    REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION,
                )
                return@setOnClickListener
            }
            try {
                bleServerThread?.shutdown()
            } catch (e: Exception) {}
            bleServerThread = BluetoothServerThread()
            bleServerThread?.start()

            mainHandler.postDelayed({
                try {
                    val advertiser = bt.bluetoothLeAdvertiser
                    if (advertiser != null) {
                        try {
                            activeAdvertiseCallback?.let { advertiser.stopAdvertising(it) }
                        } catch (ignored: Exception) {}
                        activeAdvertiseCallback = null
                        val settings =
                            AdvertiseSettings.Builder()
                                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                                .setConnectable(true)
                                .setTimeout(0)
                                .build()
                        val advertiseDataBuilder = AdvertiseData.Builder()
                        if (activeL2capPsm != -1) {
                            val psmBytes = ByteBuffer.allocate(4).putInt(activeL2capPsm).array()
                            advertiseDataBuilder.addManufacturerData(0x00E0, psmBytes)
                        }
                        val data = advertiseDataBuilder.build()
                        val scanResponse = AdvertiseData.Builder().setIncludeDeviceName(true).build()
                        val callback = object : AdvertiseCallback() {
                            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                                Log.i(
                                    TAG,
                                    "BLE connectable advertising started successfully. L2CAP PSM=$activeL2capPsm",
                                )
                                toast("BLE Connectable Advertising started (PSM $activeL2capPsm)!")
                            }

                            override fun onStartFailure(errorCode: Int) {
                                Log.e(TAG, "BLE advertising failed: $errorCode")
                                toast("BLE advertising failed: $errorCode")
                            }
                        }
                        activeAdvertiseCallback = callback
                        advertiser.startAdvertising(settings, data, scanResponse, callback)
                    } else {
                        toast("BluetoothLeAdvertiser not available")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to start BLE advertising: ${e.message}")
                }
            }, 200)
        }

        findViewById<Button>(R.id.startAdvertisingButton).setOnClickListener {
            startActivityForResult(
                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE),
                REQUEST_CODE_DISCOVERABLE,
            )
        }

        findViewById<Button>(R.id.connectLeButton).setOnClickListener {
            connectLeAndAttachTransport()
        }

        findViewById<Button>(R.id.connectAndAttachButton).setOnClickListener {
            connectRfcommAndAttachTransport()
        }

        findViewById<Button>(R.id.detachTransportButton).setOnClickListener { detachTransport() }

        findViewById<Button>(R.id.beginPermissionsSyncButton).setOnClickListener { startPermSync() }

        findViewById<Button>(R.id.requestTrustPairingButton).setOnClickListener {
            val isBtOobPairingChecked =
                findViewById<CheckBox>(R.id.btOobPairingCheckbox).isChecked
            val oobRequest =
                if (isBtOobPairingChecked) {
                    OutOfBandPairingRequest.Builder().setBluetoothLe(true).build()
                } else {
                    null
                }
            cdm.myAssociations.firstNotNullOfOrNull { associationInfo ->
                val associationId = associationInfo.id
                cdm.requestDeviceTrustPairing(
                    associationId,
                    oobRequest,
                    intArrayOf(
                        CompanionDeviceManager.TRUST_TYPE_SCREEN_AUTOMATION,
                        CompanionDeviceManager.TRUST_TYPE_PROACTIVE_ASSISTANCE,
                        CompanionDeviceManager.TRUST_TYPE_CROSS_DEVICE_AUTHENTICATION,
                    ),
                    mainExecutor,
                    object : CompanionDeviceManager.TrustPairingCallback() {
                        override fun onTrustPairingPending(intentSender: IntentSender) {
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

        findViewById<Button>(R.id.unpairButton).setOnClickListener {
            cdm.myAssociations.firstNotNullOfOrNull { associationInfo ->
                val associationId = associationInfo.id
                try {
                    val result = cdm.removeBond(associationId)
                    toast("removeBond($associationId) -> $result")
                } catch (e: Exception) {
                    toast("removeBond failed: ${e.message}")
                }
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

        try {
            bleServerThread?.shutdown()
            rfcommServerThread?.shutdown()
        } catch (ignored: Exception) {}

        bleServerThread = BluetoothServerThread()
        rfcommServerThread = RfcommServerThread()
        val requiredPermissions = arrayOf(
            android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.BLUETOOTH_ADVERTISE,
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        )
        val missingPermissions = requiredPermissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (missingPermissions.isNotEmpty()) {
            requestPermissions(missingPermissions, REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION)
        }

        if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED) {
            bleServerThread?.start()
            rfcommServerThread?.start()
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
        try {
            unregisterReceiver(bondStateReceiver)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister bondStateReceiver: ${e.message}")
        }
        super.onDestroy()
        try {
            activeAdvertiseCallback?.let { bt.bluetoothLeAdvertiser?.stopAdvertising(it) }
        } catch (ignored: Exception) {}
        activeAdvertiseCallback = null
        bleServerThread?.shutdown()
        bleServerThread = null
        rfcommServerThread?.shutdown()
        rfcommServerThread = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION) {
            if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED) {
                if (bleServerThread?.isAlive != true) bleServerThread?.start()
                if (rfcommServerThread?.isAlive != true) rfcommServerThread?.start()
            }
        }
    }

    private fun connectRfcommAndAttachTransport() {
        val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
        if (associationInfo == null || associationInfo.deviceMacAddress == null) {
            toast("No valid association to connect")
            return
        }
        val macAddress =
            associationInfo.deviceMacAddress!!.toString().uppercase(Locale.getDefault())
        val clientDevice = bt.getRemoteDevice(macAddress)
        toast("Connecting to $macAddress via RFCOMM...")
        Thread {
            try {
                if (bt.isDiscovering) {
                    bt.cancelDiscovery()
                }
                val socket = clientDevice.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID)
                socket.connect()
                rfcommClientSocket = socket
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
                mainHandler.post {
                    toast("RFCOMM socket connected & attached for association ${associationInfo.id}")
                }
            } catch (e: IOException) {
                Log.e(TAG, "Failed to connect rfcomm socket", e)
                mainHandler.post {
                    toast("Failed to connect rfcomm socket: ${e.message}")
                }
            }
        }.start()
    }

    private fun connectLeAndAttachTransport() {
        val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
        if (associationInfo == null || associationInfo.deviceMacAddress == null) {
            toast("No valid association to connect L2CAP LE socket")
            return
        }
        val macAddress =
            associationInfo.deviceMacAddress!!.toString().uppercase(Locale.getDefault())
        val clientDevice = bt.getRemoteDevice(macAddress)
        val assocId = associationInfo.id

        if (
            checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) !=
                PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            toast("Requesting BLUETOOTH_SCAN and ACCESS_FINE_LOCATION permissions...")
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.BLUETOOTH_SCAN,
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.BLUETOOTH_CONNECT,
                ),
                REQUEST_CODE_BLUETOOTH_CONNECT_PERMISSION,
            )
            return
        }

        val scanner = bt.bluetoothLeScanner
        if (scanner == null) {
            Log.w(TAG, "BLE scanner unavailable, cannot scan for L2CAP PSM")
            toast("BLE scanner unavailable")
            return
        }

        val targetName = clientDevice.name
        var foundDevice = false
        toast("Scanning for BLE target ($macAddress) to discover L2CAP PSM and connect...")

        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (foundDevice) return
                val scannedDevice = result.device
                val scannedName = result.scanRecord?.deviceName ?: scannedDevice.name
                val psmBytes = result.scanRecord?.getManufacturerSpecificData(0x00E0)
                val scannedPsm =
                    if (psmBytes != null && psmBytes.size >= 4) {
                        ByteBuffer.wrap(psmBytes).int
                    } else {
                        -1
                    }

                if (
                    scannedPsm > 0 ||
                    (targetName != null && targetName.equals(scannedName, ignoreCase = true)) ||
                    scannedDevice.address.equals(macAddress, ignoreCase = true)
                ) {
                    if (scannedPsm > 0) {
                        foundDevice = true
                        Log.i(
                            TAG,
                            "Found target BLE device on air! airAddress=${scannedDevice.address}, name=$scannedName, PSM=$scannedPsm",
                        )
                        try {
                            scanner.stopScan(this)
                        } catch (e: Exception) {}
                        mainHandler.post {
                            toast(
                                "Found BLE target (PSM $scannedPsm), opening L2CAP LE socket..."
                            )
                        }

                        Thread {
                            try {
                                Thread.sleep(300) // Allow LE scanner teardown to finish cleanly before connecting
                                Log.v(
                                    TAG,
                                    "Connecting to ${scannedDevice.address} (or $macAddress) via L2CAP LE (PSM $scannedPsm)...",
                                )
                                val socket = scannedDevice.createInsecureL2capChannel(scannedPsm)
                                socket.connect()
                                bleClientSocket = socket
                                Log.v(TAG, "Attaching client L2CAP LE socket $socket")
                                cdm.attachSystemDataTransport(
                                    assocId,
                                    socket.inputStream,
                                    socket.outputStream,
                                )
                                try {
                                    val leMacAddress = MacAddress.fromString(scannedDevice.address)
                                    val deviceId = DeviceId.Builder().setMacAddress(leMacAddress).build()
                                    cdm.createAndSetDeviceId(assocId, deviceId)
                                    Log.i(
                                        TAG,
                                        "createAndSetDeviceId called on client for association $assocId with LE MAC: $leMacAddress",
                                    )
                                } catch (e: Exception) {
                                    Log.w(TAG, "Failed calling createAndSetDeviceId on client: ${e.message}")
                                }
                                Log.i(
                                    TAG,
                                    "Socket connected ($socket) and attached on client for association $assocId",
                                )
                                mainHandler.post { toast("L2CAP LE connected & attached to CDM!") }
                            } catch (e: IOException) {
                                Log.e(TAG, "Failed to connect L2cap LE socket on PSM $scannedPsm", e)
                                mainHandler.post {
                                    toast("Failed to connect L2CAP LE socket: ${e.message}")
                                }
                            }
                        }.start()
                    } else {
                        Log.v(
                            TAG,
                            "Scanned target device but PSM not yet found in advertising data ($scannedName, address=${scannedDevice.address})",
                        )
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.e(TAG, "BLE scan failed with error $errorCode")
                mainHandler.post { toast("BLE scan failed: $errorCode") }
            }
        }

        scanner.startScan(scanCallback)
        mainHandler.postDelayed({
            if (!foundDevice) {
                Log.w(TAG, "Target/PSM not found after 10s BLE scan")
                try {
                    scanner.stopScan(scanCallback)
                } catch (e: Exception) {}
                toast("Could not discover L2CAP PSM from BLE advertisement after 10s")
            }
        }, 10000)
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
            bleClientSocket?.close()
            bleClientSocket = null
            bleActiveServerSocket?.close()
            bleActiveServerSocket = null
            rfcommClientSocket?.close()
            rfcommClientSocket = null
            rfcommActiveServerSocket?.close()
            rfcommActiveServerSocket = null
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
                serverSocket = bt.listenUsingInsecureL2capChannel()
                activeL2capPsm = serverSocket?.getPsm() ?: -1
                Log.i(TAG, "Listening for remote L2CAP LE connections on PSM $activeL2capPsm...")
                while (true) {
                    val socket = serverSocket?.accept() ?: break
                    bleActiveServerSocket = socket
                    Log.v(TAG, "Attaching L2CAP LE server socket $socket")
                    val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                    if (associationInfo != null) {
                        cdm.attachSystemDataTransport(
                            associationInfo.id,
                            socket.inputStream,
                            socket.outputStream,
                        )
                        try {
                            val leMacAddress = MacAddress.fromString(socket.remoteDevice.address)
                            val deviceId = DeviceId.Builder().setMacAddress(leMacAddress).build()
                            cdm.createAndSetDeviceId(associationInfo.id, deviceId)
                            Log.i(
                                TAG,
                                "createAndSetDeviceId called on server for association ${associationInfo.id} with LE MAC: $leMacAddress",
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed calling createAndSetDeviceId on server: ${e.message}")
                        }
                        Log.i(
                            TAG,
                            "L2CAP LE Socket connected and attached on server for " +
                                "association ${associationInfo.id}",
                        )
                        mainHandler.post {
                            toast("L2CAP LE socket connected & attached on server!")
                        }
                    }
                }
            } catch (e: IOException) {
                Log.v(TAG, "Server thread closed or failed: ${e.message}")
            }
        }

        fun shutdown() {
            try {
                serverSocket?.close()
                bleActiveServerSocket?.close()
                bleActiveServerSocket = null
                bleClientSocket?.close()
                bleClientSocket = null
                val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                if (associationInfo != null) {
                    cdm.detachSystemDataTransport(associationInfo.id)
                }
            } catch (e: IOException) {
                Log.v(TAG, "Error shutting down server socket: ${e.message}")
            }
        }
    }

    private inner class RfcommServerThread : Thread() {
        private var serverSocket: BluetoothServerSocket? = null

        override fun run() {
            try {
                Log.i(TAG, "Listening for remote RFCOMM connections on $SERVICE_UUID...")
                serverSocket = bt.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                while (true) {
                    val socket = serverSocket?.accept() ?: break
                    rfcommActiveServerSocket = socket
                    Log.v(TAG, "Attaching RFCOMM server socket $socket")
                    val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                    if (associationInfo != null) {
                        cdm.attachSystemDataTransport(
                            associationInfo.id,
                            socket.inputStream,
                            socket.outputStream,
                        )
                        Log.i(
                            TAG,
                            "Socket connected and attached on RFCOMM server for " +
                                "association ${associationInfo.id}",
                        )
                        mainHandler.post {
                            toast("RFCOMM socket connected & attached on server!")
                        }
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "RFCOMM server thread closed or failed: ${e.message}")
            }
        }

        fun shutdown() {
            try {
                serverSocket?.close()
                rfcommActiveServerSocket?.close()
                rfcommActiveServerSocket = null
                rfcommClientSocket?.close()
                rfcommClientSocket = null
                val associationInfo = cdm.myAssociations.maxByOrNull { it.id }
                if (associationInfo != null) {
                    cdm.detachSystemDataTransport(associationInfo.id)
                }
            } catch (e: IOException) {
                Log.v(TAG, "Error shutting down RFCOMM server socket: ${e.message}")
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

            val bondStateString =
                if (macAddress != "Unknown Address") {
                    try {
                        when (
                            bt.getRemoteDevice(
                                    macAddress.uppercase(Locale.getDefault())
                                )
                                .bondState
                        ) {
                            BluetoothDevice.BOND_BONDED -> "Bonded"
                            BluetoothDevice.BOND_BONDING -> "Bonding"
                            BluetoothDevice.BOND_NONE -> "Not Bonded"
                            else -> "Unknown Bond"
                        }
                    } catch (e: Exception) {
                        "Invalid MAC"
                    }
                } else {
                    "No MAC"
                }

            val radioButton =
                RadioButton(this).apply {
                    text =
                        "$displayName ($macAddress) - [$profileString] - [$bondStateString] - [$timeString]"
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
