/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.bluetooth.cts

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothQualityReport
import android.bluetooth.BluetoothQualityReport.BqrCommon
import android.bluetooth.BluetoothQualityReport.BqrConnectFail
import android.bluetooth.BluetoothQualityReport.BqrEnergyMonitor
import android.bluetooth.BluetoothQualityReport.BqrRfStats
import android.bluetooth.BluetoothQualityReport.BqrVsA2dpChoppy
import android.bluetooth.BluetoothQualityReport.BqrVsLsto
import android.bluetooth.BluetoothQualityReport.BqrVsScoChoppy
import android.os.Parcel
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Expect
import com.google.common.truth.Truth.assertThat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertFailsWith
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BluetoothQualityReportTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val expect = Expect.create()

    private fun assertBqrCommon(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR Common
        val bqrCommon = bqr.bqrCommon
        assertThat(bqrCommon).isNotNull()
        assertThat(bqr.qualityReportId).isEqualTo(bqrp.qualityReportId)
        if (
            (bqr.qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR) ||
                (bqr.qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS)
        ) {
            return
        }
        assertThat(bqrCommon!!.packetType).isEqualTo(bqrp.packetType)
        assertThat(BqrCommon.packetTypeToString(bqrCommon.packetType)).isEqualTo("TYPE_NULL")
        assertThat(bqrCommon.connectionHandle).isEqualTo(bqrp.connectionHandle)
        assertThat(BqrCommon.connectionRoleToString(bqrCommon.connectionRole))
            .isEqualTo(bqrp.connectionRoleCentral)
        assertThat(bqrCommon.connectionRole).isEqualTo(bqrp.connectionRole)
        assertThat(bqrCommon.txPowerLevel).isEqualTo(bqrp.txPowerLevel)
        assertThat(bqrCommon.rssi).isEqualTo(bqrp.rssi)
        assertThat(bqrCommon.snr).isEqualTo(bqrp.snr)
        assertThat(bqrCommon.unusedAfhChannelCount).isEqualTo(bqrp.unusedAfhChannelCount)
        assertThat(bqrCommon.afhSelectUnidealChannelCount)
            .isEqualTo(bqrp.afhSelectUnidealChannelCount)
        assertThat(bqrCommon.lsto).isEqualTo(bqrp.lsto)
        assertThat(bqrCommon.piconetClock).isEqualTo(bqrp.piconetClock)
        assertThat(bqrCommon.retransmissionCount).isEqualTo(bqrp.retransmissionCount)
        assertThat(bqrCommon.noRxCount).isEqualTo(bqrp.noRxCount)
        assertThat(bqrCommon.nakCount).isEqualTo(bqrp.nakCount)
        assertThat(bqrCommon.lastTxAckTimestamp).isEqualTo(bqrp.lastTxAckTimestamp)
        assertThat(bqrCommon.flowOffCount).isEqualTo(bqrp.flowOffCount)
        assertThat(bqrCommon.lastFlowOnTimestamp).isEqualTo(bqrp.lastFlowOnTimestamp)
        assertThat(bqrCommon.overflowCount).isEqualTo(bqrp.overflowCount)
        assertThat(bqrCommon.underflowCount).isEqualTo(bqrp.underflowCount)
        assertThat(bqrCommon.calFailedItemCount).isEqualTo(bqrp.calFailedItemCount)
    }

    private fun assertBqrV6Common(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR Common
        val bqrCommon = bqr.bqrCommon
        expect.that(bqrCommon).isNotNull()
        expect.that(bqr.qualityReportId).isEqualTo(bqrp.qualityReportId)
        if (
            (bqr.qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR) ||
                (bqr.qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS)
        ) {
            return
        }
        expect.that(bqrCommon!!.packetType).isEqualTo(bqrp.packetType)
        expect.that(BqrCommon.packetTypeToString(bqrCommon.packetType)).isEqualTo("TYPE_NULL")
        expect.that(bqrCommon.connectionHandle).isEqualTo(bqrp.connectionHandle)
        expect
            .that(BqrCommon.connectionRoleToString(bqrCommon.connectionRole))
            .isEqualTo(bqrp.connectionRoleCentral)
        expect.that(bqrCommon.connectionRole).isEqualTo(bqrp.connectionRole)
        expect.that(bqrCommon.txPowerLevel).isEqualTo(bqrp.txPowerLevel)
        expect.that(bqrCommon.rssi).isEqualTo(bqrp.rssi)
        expect.that(bqrCommon.snr).isEqualTo(bqrp.snr)
        expect.that(bqrCommon.unusedAfhChannelCount).isEqualTo(bqrp.unusedAfhChannelCount)
        expect
            .that(bqrCommon.afhSelectUnidealChannelCount)
            .isEqualTo(bqrp.afhSelectUnidealChannelCount)
        expect.that(bqrCommon.lsto).isEqualTo(bqrp.lsto)
        expect.that(bqrCommon.piconetClock).isEqualTo(bqrp.piconetClock)
        expect.that(bqrCommon.retransmissionCount).isEqualTo(bqrp.retransmissionCount)
        expect.that(bqrCommon.noRxCount).isEqualTo(bqrp.noRxCount)
        expect.that(bqrCommon.nakCount).isEqualTo(bqrp.nakCount)
        expect.that(bqrCommon.lastTxAckTimestamp).isEqualTo(bqrp.lastTxAckTimestamp)
        expect.that(bqrCommon.flowOffCount).isEqualTo(bqrp.flowOffCount)
        expect.that(bqrCommon.lastFlowOnTimestamp).isEqualTo(bqrp.lastFlowOnTimestamp)
        expect.that(bqrCommon.overflowCount).isEqualTo(bqrp.overflowCount)
        expect.that(bqrCommon.underflowCount).isEqualTo(bqrp.underflowCount)
        expect.that(bqrCommon.calFailedItemCount).isEqualTo(bqrp.calFailedItemCount)

        expect.that(bqrCommon.txTotalPackets).isEqualTo(bqrp.txTotalPackets)
        expect.that(bqrCommon.txUnackPackets).isEqualTo(bqrp.txUnackPackets)
        expect.that(bqrCommon.txFlushPackets).isEqualTo(bqrp.txFlushPackets)
        expect.that(bqrCommon.txLastSubeventPackets).isEqualTo(bqrp.txLastSubeventPackets)
        expect.that(bqrCommon.crcErrorPackets).isEqualTo(bqrp.crcErrorPackets)
        expect.that(bqrCommon.rxDupPackets).isEqualTo(bqrp.rxDupPackets)
        expect.that(bqrCommon.rxUnRecvPackets).isEqualTo(bqrp.rxUnRecvPackets)
        expect.that(bqrCommon.coexInfoMask).isEqualTo(bqrp.coexInfoMask)
    }

    private fun assertBqrApproachLsto(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR VS LSTO
        val bqrVsLsto = bqr.bqrEvent as BqrVsLsto
        assertThat(bqrVsLsto).isNotNull()
        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Approaching LSTO")
        assertThat(bqrVsLsto.connState).isEqualTo(bqrp.connState.toInt() and 0xFF)
        assertThat(BqrVsLsto.connStateToString(bqrVsLsto.connState)).isEqualTo("CONN_UNPARK_ACTIVE")
        assertThat(bqrVsLsto.basebandStats).isEqualTo(bqrp.basebandStats)
        assertThat(bqrVsLsto.slotsUsed).isEqualTo(bqrp.slotsUsed)
        assertThat(bqrVsLsto.cxmDenials).isEqualTo(bqrp.cxmDenials)
        assertThat(bqrVsLsto.txSkipped).isEqualTo(bqrp.txSkipped)
        assertThat(bqrVsLsto.rfLoss).isEqualTo(bqrp.rfLoss)
        assertThat(bqrVsLsto.nativeClock).isEqualTo(bqrp.nativeClock)
        assertThat(bqrVsLsto.lastTxAckTimestamp).isEqualTo(bqrp.lastTxAckTimestampLsto)
        assertThat(bqrVsLsto.describeContents()).isEqualTo(0)
    }

    private fun assertBqrA2dpChoppy(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR VS A2DP Choppy
        val bqrVsA2dpChoppy = bqr.bqrEvent as BqrVsA2dpChoppy
        assertThat(bqrVsA2dpChoppy).isNotNull()
        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("A2DP choppy")
        assertThat(bqrVsA2dpChoppy.arrivalTime).isEqualTo(bqrp.arrivalTime)
        assertThat(bqrVsA2dpChoppy.scheduleTime).isEqualTo(bqrp.scheduleTime)
        assertThat(bqrVsA2dpChoppy.glitchCount).isEqualTo(bqrp.glitchCountA2dp)
        assertThat(bqrVsA2dpChoppy.txCxmDenials).isEqualTo(bqrp.txCxmDenialsA2dp)
        assertThat(bqrVsA2dpChoppy.rxCxmDenials).isEqualTo(bqrp.rxCxmDenialsA2dp)
        assertThat(bqrVsA2dpChoppy.aclTxQueueLength).isEqualTo(bqrp.aclTxQueueLength)
        assertThat(bqrVsA2dpChoppy.linkQuality).isEqualTo(bqrp.linkQuality)
        assertThat(BqrVsA2dpChoppy.linkQualityToString(bqrVsA2dpChoppy.linkQuality))
            .isEqualTo("MEDIUM")
        assertThat(bqrVsA2dpChoppy.describeContents()).isEqualTo(0)
    }

    private fun assertBqrScoChoppy(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR VS SCO Choppy
        val bqrVsScoChoppy = bqr.bqrEvent as BqrVsScoChoppy
        assertThat(bqrVsScoChoppy).isNotNull()
        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("SCO choppy")
        assertThat(bqrVsScoChoppy.glitchCount).isEqualTo(bqrp.glitchCountSco)
        assertThat(bqrVsScoChoppy.intervalEsco).isEqualTo(bqrp.intervalEsco)
        assertThat(bqrVsScoChoppy.windowEsco).isEqualTo(bqrp.windowEsco)
        assertThat(bqrVsScoChoppy.airFormat).isEqualTo(bqrp.airFormat)
        assertThat(BqrVsScoChoppy.airFormatToString(bqrVsScoChoppy.airFormat)).isEqualTo("CVSD")
        assertThat(bqrVsScoChoppy.instanceCount).isEqualTo(bqrp.instanceCount)
        assertThat(bqrVsScoChoppy.txCxmDenials).isEqualTo(bqrp.txCxmDenialsSco)
        assertThat(bqrVsScoChoppy.rxCxmDenials).isEqualTo(bqrp.rxCxmDenialsSco)
        assertThat(bqrVsScoChoppy.txAbortCount).isEqualTo(bqrp.txAbortCount)
        assertThat(bqrVsScoChoppy.lateDispatch).isEqualTo(bqrp.lateDispatch)
        assertThat(bqrVsScoChoppy.micIntrMiss).isEqualTo(bqrp.micIntrMiss)
        assertThat(bqrVsScoChoppy.lpaIntrMiss).isEqualTo(bqrp.lpaIntrMiss)
        assertThat(bqrVsScoChoppy.sprIntrMiss).isEqualTo(bqrp.sprIntrMiss)
        assertThat(bqrVsScoChoppy.plcFillCount).isEqualTo(bqrp.plcFillCount)
        assertThat(bqrVsScoChoppy.plcDiscardCount).isEqualTo(bqrp.plcDiscardCount)
        assertThat(bqrVsScoChoppy.missedInstanceCount).isEqualTo(bqrp.missedInstanceCount)
        assertThat(bqrVsScoChoppy.txRetransmitSlotCount).isEqualTo(bqrp.txRetransmitSlotCount)
        assertThat(bqrVsScoChoppy.rxRetransmitSlotCount).isEqualTo(bqrp.rxRetransmitSlotCount)
        assertThat(bqrVsScoChoppy.goodRxFrameCount).isEqualTo(bqrp.goodRxFrameCount)
        assertThat(bqrVsScoChoppy.describeContents()).isEqualTo(0)
    }

    private fun assertBqrEnergyMonitor(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        val bqrEnergyMonitor = bqr.bqrEvent as BqrEnergyMonitor
        expect.that(bqrEnergyMonitor).isNotNull()
        expect
            .that(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Energy Monitor")
        expect
            .that(bqrp.avgCurrentConsume)
            .isEqualTo(bqrEnergyMonitor.averageCurrentConsumptionMicroamps)
        expect.that(bqrp.idleTotalTime).isEqualTo(bqrEnergyMonitor.idleStateTotalTimeMillis)
        expect.that(bqrp.idleStateEnterCount).isEqualTo(bqrEnergyMonitor.idleStateEnterCount)
        expect.that(bqrp.activeTotalTime).isEqualTo(bqrEnergyMonitor.activeStateTotalTimeMillis)
        expect.that(bqrp.activeStateEnterCount).isEqualTo(bqrEnergyMonitor.activeStateEnterCount)
        expect.that(bqrp.bredrTxTotalTime).isEqualTo(bqrEnergyMonitor.bredrTxTotalTimeMillis)
        expect.that(bqrp.bredrTxStateEnterCount).isEqualTo(bqrEnergyMonitor.bredrTxStateEnterCount)
        expect
            .that(bqrp.bredrTxAvgPowerLevel)
            .isEqualTo(bqrEnergyMonitor.bredrAverageTxPowerLeveldBm)
        expect.that(bqrp.bredrRxTotalTime).isEqualTo(bqrEnergyMonitor.bredrRxTotalTimeMillis)
        expect.that(bqrp.bredrRxStateEnterCount).isEqualTo(bqrEnergyMonitor.bredrRxStateEnterCount)
        expect.that(bqrp.leTxTotalTime).isEqualTo(bqrEnergyMonitor.leTsTotalTimeMillis)
        expect.that(bqrp.leTxStateEnterCount).isEqualTo(bqrEnergyMonitor.leTxStateEnterCount)
        expect.that(bqrp.leTxAvgPowerLevel).isEqualTo(bqrEnergyMonitor.leAverageTxPowerLeveldBm)
        expect.that(bqrp.leRxTotalTime).isEqualTo(bqrEnergyMonitor.leRxTotalTimeMillis)
        expect.that(bqrp.leRxStateEnterCount).isEqualTo(bqrEnergyMonitor.leRxStateEnterCount)
        expect.that(bqrp.reportTotalTime).isEqualTo(bqrEnergyMonitor.powerDataTotalTimeMillis)
        expect
            .that(bqrp.rxActiveOneChainTime)
            .isEqualTo(bqrEnergyMonitor.rxSingleChainActiveDurationMillis)
        expect
            .that(bqrp.rxActiveTwoChainTime)
            .isEqualTo(bqrEnergyMonitor.rxDualChainActiveDurationMillis)
        expect
            .that(bqrp.txiPaActiveOneChainTime)
            .isEqualTo(bqrEnergyMonitor.txInternalPaSingleChainActiveDurationMillis)
        expect
            .that(bqrp.txiPaActiveTwoChainTime)
            .isEqualTo(bqrEnergyMonitor.txInternalPaDualChainActiveDurationMillis)
        expect
            .that(bqrp.txePaActiveOneChainTime)
            .isEqualTo(bqrEnergyMonitor.txExternalPaSingleChainActiveDurationMillis)
        expect
            .that(bqrp.txePaActiveTwoChainTime)
            .isEqualTo(bqrEnergyMonitor.txExternalPaDualChainActiveDurationMillis)
        expect.that(bqrEnergyMonitor.describeContents()).isEqualTo(0)
    }

    private fun assertBqrConnectFail(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        // BQR VS Connect Fail
        val bqrConnectFail = bqr.bqrEvent as BqrConnectFail
        assertThat(bqrConnectFail).isNotNull()
        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Connect fail")
        assertThat(bqrConnectFail.failReason).isEqualTo(bqrp.failReason)
        assertThat(bqrConnectFail.describeContents()).isEqualTo(0)
    }

    private fun assertBqrRfStats(bqrp: BqrParameters, bqr: BluetoothQualityReport) {
        val bqrRfStats = bqr.bqrEvent as BqrRfStats
        expect.that(bqrRfStats).isNotNull()
        expect
            .that(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("RF Stats")
        expect.that(bqrp.extensionInfo).isEqualTo(bqrRfStats.extensionInfo)
        expect.that(bqrp.reportTimePeriod).isEqualTo(bqrRfStats.performanceDurationMillis)
        expect.that(bqrp.txPoweriPaBf).isEqualTo(bqrRfStats.txPowerInternalPaBeamformingCount)
        expect.that(bqrp.txPowerePaBf).isEqualTo(bqrRfStats.txPowerExternalPaBeamformingCount)
        expect.that(bqrp.txPoweriPaDiv).isEqualTo(bqrRfStats.txPowerInternalPaDiversityCount)
        expect.that(bqrp.txPowerePaDiv).isEqualTo(bqrRfStats.txPowerExternalPaDiversityCount)
        expect.that(bqrp.rssiChainOver50).isEqualTo(bqrRfStats.packetsWithRssiAboveMinus50dBm)
        expect.that(bqrp.rssiChain50To55).isEqualTo(bqrRfStats.packetsWithRssi50To55dBm)
        expect.that(bqrp.rssiChain55To60).isEqualTo(bqrRfStats.packetsWithRssi55To60dBm)
        expect.that(bqrp.rssiChain60To65).isEqualTo(bqrRfStats.packetsWithRssi60To65dBm)
        expect.that(bqrp.rssiChain65To70).isEqualTo(bqrRfStats.packetsWithRssi65To70dBm)
        expect.that(bqrp.rssiChain70To75).isEqualTo(bqrRfStats.packetsWithRssi70To75dBm)
        expect.that(bqrp.rssiChain75To80).isEqualTo(bqrRfStats.packetsWithRssi75To80dBm)
        expect.that(bqrp.rssiChain80To85).isEqualTo(bqrRfStats.packetsWithRssi80To85dBm)
        expect.that(bqrp.rssiChain85To90).isEqualTo(bqrRfStats.packetsWithRssi85To90dBm)
        expect.that(bqrp.rssiChainUnder90).isEqualTo(bqrRfStats.packetsWithRssiBelowMinus90dBm)
        expect.that(bqrp.rssiDeltaUnder2).isEqualTo(bqrRfStats.packetsWithRssiDeltaBelow2dBm)
        expect.that(bqrp.rssiDelta2To5).isEqualTo(bqrRfStats.packetsWithRssiDelta2To5dBm)
        expect.that(bqrp.rssiDelta5To8).isEqualTo(bqrRfStats.packetsWithRssiDelta5To8dBm)
        expect.that(bqrp.rssiDelta8To11).isEqualTo(bqrRfStats.packetsWithRssiDelta8To11dBm)
        expect.that(bqrp.rssiDeltaOver11).isEqualTo(bqrRfStats.packetsWithRssiDeltaAbove11dBm)
        expect.that(bqrRfStats.describeContents()).isEqualTo(0)
    }

    private fun initBqrCommon(
        bqrp: BqrParameters,
        remoteAddr: String,
        lmpVer: Int,
        lmpSubVer: Int,
        manufacturerId: Int,
        remoteName: String,
        remoteCoD: Int,
    ): BluetoothQualityReport {
        val bluetoothClass = getBluetoothClassHelper(remoteCoD)

        val bqr =
            BluetoothQualityReport.Builder(bqrp.getByteArray())
                .setRemoteAddress(remoteAddr)
                .setLmpVersion(lmpVer)
                .setLmpSubVersion(lmpSubVer)
                .setManufacturerId(manufacturerId)
                .setRemoteName(remoteName)
                .setBluetoothClass(bluetoothClass)
                .build()

        Log.i(TAG, bqr.toString())

        assertThat(bqr.remoteAddress).isEqualTo(remoteAddr)
        assertThat(bqr.lmpVersion).isEqualTo(lmpVer)
        assertThat(bqr.lmpSubVersion).isEqualTo(lmpSubVer)
        assertThat(bqr.manufacturerId).isEqualTo(manufacturerId)
        assertThat(bqr.remoteName).isEqualTo(remoteName)
        assertThat(bqr.bluetoothClass).isEqualTo(bluetoothClass)

        assertBqrCommon(bqrp, bqr)

        return bqr
    }

    @Test
    fun bqrMonitor() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR)

        initBqrCommon(bqrp, remoteAddress, lmpVer, lmpSubVer, manufacturerId, remoteName, remoteCoD)
    }

    @Test
    fun bqrApproachLsto() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrApproachLsto(bqrp, bqr)
    }

    @Test
    fun bqrA2dpChoppy() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrA2dpChoppy(bqrp, bqr)
    }

    @Test
    fun bqrScoChoppy() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrScoChoppy(bqrp, bqr)
    }

    @Test
    fun bqrEnergyMonitor() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrEnergyMonitor(bqrp, bqr)
    }

    @Test
    fun bqrConnectFail() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrConnectFail(bqrp, bqr)

        val bqrConnectFail = bqr.bqrEvent as BqrConnectFail
        assertThat(bqrConnectFail).isNotNull()

        assertThat(BqrConnectFail.connectFailIdToString(BqrConnectFail.CONNECT_FAIL_ID_NO_ERROR))
            .isEqualTo("No error")
        assertThat(
                BqrConnectFail.connectFailIdToString(BqrConnectFail.CONNECT_FAIL_ID_PAGE_TIMEOUT)
            )
            .isEqualTo("Page Timeout")
        assertThat(
                BqrConnectFail.connectFailIdToString(
                    BqrConnectFail.CONNECT_FAIL_ID_CONNECTION_TIMEOUT
                )
            )
            .isEqualTo("Connection Timeout")
        assertThat(
                BqrConnectFail.connectFailIdToString(
                    BqrConnectFail.CONNECT_FAIL_ID_ACL_ALREADY_EXIST
                )
            )
            .isEqualTo("ACL already exists")
        assertThat(
                BqrConnectFail.connectFailIdToString(BqrConnectFail.CONNECT_FAIL_ID_CONTROLLER_BUSY)
            )
            .isEqualTo("Controller busy")
        assertThat(BqrConnectFail.connectFailIdToString(0xFF)).isEqualTo("INVALID")
    }

    @Test
    fun bqrRfStats() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertBqrRfStats(bqrp, bqr)
    }

    @Test
    fun defaultNameAddress() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR)

        val bluetoothClass = getBluetoothClassHelper(remoteCoD)

        val bqr =
            BluetoothQualityReport.Builder(bqrp.getByteArray())
                .setRemoteAddress("123456123456")
                .setLmpVersion(lmpVer)
                .setLmpSubVersion(lmpSubVer)
                .setManufacturerId(manufacturerId)
                .setBluetoothClass(bluetoothClass)
                .build()

        assertThat(bqr.remoteAddress).isEqualTo(defaultAddress)
        assertThat(bqr.remoteName).isEqualTo(defaultName)
    }

    @Test
    fun invalidQualityReportId() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = 123.toByte()
        assertThat(bqrp.qualityReportId.toInt()).isEqualTo(123)

        assertFailsWith<IllegalArgumentException> {
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )
        }
    }

    @Test
    fun invalidRawData() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        val bluetoothClass = getBluetoothClassHelper(remoteCoD)

        for (id in BqrParameters.qualityReportIdArray) {
            bqrp.qualityReportId = id.toByte()
            assertThat(bqrp.qualityReportId.toInt()).isEqualTo(id)

            var rawData = byteArrayOf(0)

            when (id) {
                BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR ->
                    rawData = ByteBuffer.allocate(BqrParameters.bqrCommonSize - 1).array()
                BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO ->
                    rawData =
                        ByteBuffer.allocate(
                                BqrParameters.bqrCommonSize + BqrParameters.bqrVsLstoSize - 1
                            )
                            .array()
                BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY ->
                    rawData =
                        ByteBuffer.allocate(
                                BqrParameters.bqrCommonSize + BqrParameters.bqrVsA2dpChoppySize - 1
                            )
                            .array()
                BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY ->
                    rawData =
                        ByteBuffer.allocate(
                                BqrParameters.bqrCommonSize + BqrParameters.bqrVsScoChoppySize - 1
                            )
                            .array()
                BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL ->
                    rawData =
                        ByteBuffer.allocate(
                                BqrParameters.bqrCommonSize + BqrParameters.bqrVsScoChoppySize - 1
                            )
                            .array()
            }

            val data = rawData

            assertFailsWith<IllegalArgumentException> {
                BluetoothQualityReport.Builder(data)
                    .setRemoteAddress(remoteAddress)
                    .setLmpVersion(lmpVer)
                    .setLmpSubVersion(lmpSubVer)
                    .setManufacturerId(manufacturerId)
                    .setRemoteName(remoteName)
                    .setBluetoothClass(bluetoothClass)
                    .build()
            }
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_BLUETOOTH_QUALITY_REPORT_V8)
    fun readWriteBqrParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        for (id in BqrParameters.qualityReportIdArray) {
            if (
                (id == BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR) ||
                    (id == BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS)
            ) {
                continue
            }
            bqrp.qualityReportId = id.toByte()
            assertThat(bqrp.qualityReportId.toInt()).isEqualTo(id)

            val bqr =
                initBqrCommon(
                    bqrp,
                    remoteAddress,
                    lmpVer,
                    lmpSubVer,
                    manufacturerId,
                    remoteName,
                    remoteCoD,
                )

            val parcel = Parcel.obtain()
            bqr.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)

            val bqrFromParcel = BluetoothQualityReport.CREATOR.createFromParcel(parcel)

            assertBqrCommon(bqrp, bqrFromParcel)

            when (id) {
                BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR -> {}
                BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO ->
                    assertBqrApproachLsto(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY ->
                    assertBqrA2dpChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY -> assertBqrScoChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL ->
                    assertBqrConnectFail(bqrp, bqr)
            }
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_BLUETOOTH_QUALITY_REPORT_V8)
    fun readWriteBqrParcelV6Flag() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        for (id in BqrParameters.qualityReportIdArray) {
            bqrp.qualityReportId = id.toByte()
            assertThat(bqrp.qualityReportId.toInt()).isEqualTo(id)

            val bqr =
                initBqrCommon(
                    bqrp,
                    remoteAddress,
                    lmpVer,
                    lmpSubVer,
                    manufacturerId,
                    remoteName,
                    remoteCoD,
                )

            val parcel = Parcel.obtain()
            bqr.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)

            val bqrFromParcel = BluetoothQualityReport.CREATOR.createFromParcel(parcel)

            assertBqrV6Common(bqrp, bqrFromParcel)

            when (id) {
                BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR -> {}
                BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO ->
                    assertBqrApproachLsto(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY ->
                    assertBqrA2dpChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY -> assertBqrScoChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL ->
                    assertBqrConnectFail(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR ->
                    assertBqrEnergyMonitor(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS -> assertBqrRfStats(bqrp, bqr)
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_BLUETOOTH_QUALITY_REPORT_V8)
    fun readWriteBqrParcelV8Flag() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        for (id in BqrParameters.qualityReportIdArray) {
            bqrp.qualityReportId = id.toByte()
            assertThat(bqrp.qualityReportId.toInt()).isEqualTo(id)

            val bqr =
                initBqrCommon(
                    bqrp,
                    remoteAddress,
                    lmpVer,
                    lmpSubVer,
                    manufacturerId,
                    remoteName,
                    remoteCoD,
                )

            val parcel = Parcel.obtain()
            bqr.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)

            val bqrFromParcel = BluetoothQualityReport.CREATOR.createFromParcel(parcel)

            assertBqrV6Common(bqrp, bqrFromParcel)

            when (id) {
                BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR -> {
                    /* no-op */
                }
                BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO ->
                    assertBqrApproachLsto(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY ->
                    assertBqrA2dpChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY -> assertBqrScoChoppy(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL ->
                    assertBqrConnectFail(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR ->
                    assertBqrEnergyMonitor(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS -> assertBqrRfStats(bqrp, bqr)
                BluetoothQualityReport.QUALITY_REPORT_ID_LEA_CHOPPY -> {
                    /* no-op */
                }
            }
        }
    }

    @Test
    fun readWriteBqrCommonParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Quality monitor")

        val parcel = Parcel.obtain()
        bqr.bqrCommon!!.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val bqrCommonFromParcel = BqrCommon.CREATOR.createFromParcel(parcel)

        // BQR Common
        assertThat(bqrCommonFromParcel).isNotNull()
        assertThat(bqrCommonFromParcel.packetType).isEqualTo(bqrp.packetType)
        assertThat(BqrCommon.packetTypeToString(bqrCommonFromParcel.packetType))
            .isEqualTo("TYPE_NULL")
        assertThat(bqrCommonFromParcel.connectionHandle).isEqualTo(bqrp.connectionHandle)
        assertThat(BqrCommon.connectionRoleToString(bqrCommonFromParcel.connectionRole))
            .isEqualTo(bqrp.connectionRoleCentral)
        assertThat(bqrCommonFromParcel.txPowerLevel).isEqualTo(bqrp.txPowerLevel)
        assertThat(bqrCommonFromParcel.rssi).isEqualTo(bqrp.rssi)
        assertThat(bqrCommonFromParcel.snr).isEqualTo(bqrp.snr)
        assertThat(bqrCommonFromParcel.unusedAfhChannelCount).isEqualTo(bqrp.unusedAfhChannelCount)
        assertThat(bqrCommonFromParcel.afhSelectUnidealChannelCount)
            .isEqualTo(bqrp.afhSelectUnidealChannelCount)
        assertThat(bqrCommonFromParcel.lsto).isEqualTo(bqrp.lsto)
        assertThat(bqrCommonFromParcel.piconetClock).isEqualTo(bqrp.piconetClock)
        assertThat(bqrCommonFromParcel.retransmissionCount).isEqualTo(bqrp.retransmissionCount)
        assertThat(bqrCommonFromParcel.noRxCount).isEqualTo(bqrp.noRxCount)
        assertThat(bqrCommonFromParcel.nakCount).isEqualTo(bqrp.nakCount)
        assertThat(bqrCommonFromParcel.lastTxAckTimestamp).isEqualTo(bqrp.lastTxAckTimestamp)
        assertThat(bqrCommonFromParcel.flowOffCount).isEqualTo(bqrp.flowOffCount)
        assertThat(bqrCommonFromParcel.lastFlowOnTimestamp).isEqualTo(bqrp.lastFlowOnTimestamp)
        assertThat(bqrCommonFromParcel.overflowCount).isEqualTo(bqrp.overflowCount)
        assertThat(bqrCommonFromParcel.underflowCount).isEqualTo(bqrp.underflowCount)
    }

    @Test
    fun readWriteBqrVsApproachLstoParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Approaching LSTO")

        val bqrVsLsto = bqr.bqrEvent as BqrVsLsto
        assertThat(bqrVsLsto).isNotNull()
        val parcel = Parcel.obtain()
        bqrVsLsto.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val bqrVsLstoFromParcel = BqrVsLsto.CREATOR.createFromParcel(parcel)

        // BQR VS LSTO
        assertThat(bqrVsLstoFromParcel).isNotNull()
        assertThat(bqrVsLstoFromParcel.connState).isEqualTo(bqrp.connState.toInt() and 0xFF)
        assertThat(BqrVsLsto.connStateToString(bqrVsLstoFromParcel.connState))
            .isEqualTo("CONN_UNPARK_ACTIVE")
        assertThat(bqrVsLstoFromParcel.basebandStats).isEqualTo(bqrp.basebandStats)
        assertThat(bqrVsLstoFromParcel.slotsUsed).isEqualTo(bqrp.slotsUsed)
        assertThat(bqrVsLstoFromParcel.cxmDenials).isEqualTo(bqrp.cxmDenials)
        assertThat(bqrVsLstoFromParcel.txSkipped).isEqualTo(bqrp.txSkipped)
        assertThat(bqrVsLstoFromParcel.rfLoss).isEqualTo(bqrp.rfLoss)
        assertThat(bqrVsLstoFromParcel.nativeClock).isEqualTo(bqrp.nativeClock)
        assertThat(bqrVsLstoFromParcel.lastTxAckTimestamp).isEqualTo(bqrp.lastTxAckTimestampLsto)
        assertThat(bqrVsLstoFromParcel.describeContents()).isEqualTo(0)
    }

    @Test
    fun readWriteBqrVsA2dpChoppyParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("A2DP choppy")

        val bqrVsA2dpChoppy = bqr.bqrEvent as BqrVsA2dpChoppy
        assertThat(bqrVsA2dpChoppy).isNotNull()
        val parcel = Parcel.obtain()
        bqrVsA2dpChoppy.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val bqrVsA2dpChoppyFromParcel = BqrVsA2dpChoppy.CREATOR.createFromParcel(parcel)

        // BQR VS A2DP Choppy
        assertThat(bqrVsA2dpChoppyFromParcel).isNotNull()
        assertThat(bqrVsA2dpChoppyFromParcel.arrivalTime).isEqualTo(bqrp.arrivalTime)
        assertThat(bqrVsA2dpChoppyFromParcel.scheduleTime).isEqualTo(bqrp.scheduleTime)
        assertThat(bqrVsA2dpChoppyFromParcel.glitchCount).isEqualTo(bqrp.glitchCountA2dp)
        assertThat(bqrVsA2dpChoppyFromParcel.txCxmDenials).isEqualTo(bqrp.txCxmDenialsA2dp)
        assertThat(bqrVsA2dpChoppyFromParcel.rxCxmDenials).isEqualTo(bqrp.rxCxmDenialsA2dp)
        assertThat(bqrVsA2dpChoppyFromParcel.aclTxQueueLength).isEqualTo(bqrp.aclTxQueueLength)
        assertThat(bqrVsA2dpChoppyFromParcel.linkQuality).isEqualTo(bqrp.linkQuality)
        assertThat(BqrVsA2dpChoppy.linkQualityToString(bqrVsA2dpChoppyFromParcel.linkQuality))
            .isEqualTo("MEDIUM")
        assertThat(bqrVsA2dpChoppyFromParcel.describeContents()).isEqualTo(0)
    }

    @Test
    fun readWriteBqrVsScoChoppyParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY.toByte()
        assertThat(BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY)
            .isEqualTo(bqrp.qualityReportId.toInt())

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("SCO choppy")

        val bqrVsScoChoppy = bqr.bqrEvent as BqrVsScoChoppy
        assertThat(bqrVsScoChoppy).isNotNull()
        val parcel = Parcel.obtain()
        bqrVsScoChoppy.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val bqrVsScoChoppyFromParcel = BqrVsScoChoppy.CREATOR.createFromParcel(parcel)

        // BQR VS SCO Choppy
        assertThat(bqrVsScoChoppyFromParcel).isNotNull()
        assertThat(bqrVsScoChoppyFromParcel.glitchCount).isEqualTo(bqrp.glitchCountSco)
        assertThat(bqrVsScoChoppyFromParcel.intervalEsco).isEqualTo(bqrp.intervalEsco)
        assertThat(bqrVsScoChoppyFromParcel.windowEsco).isEqualTo(bqrp.windowEsco)
        assertThat(bqrVsScoChoppyFromParcel.airFormat).isEqualTo(bqrp.airFormat)
        assertThat(BqrVsScoChoppy.airFormatToString(bqrVsScoChoppyFromParcel.airFormat))
            .isEqualTo("CVSD")
        assertThat(bqrVsScoChoppyFromParcel.instanceCount).isEqualTo(bqrp.instanceCount)
        assertThat(bqrVsScoChoppyFromParcel.txCxmDenials).isEqualTo(bqrp.txCxmDenialsSco)
        assertThat(bqrVsScoChoppyFromParcel.rxCxmDenials).isEqualTo(bqrp.rxCxmDenialsSco)
        assertThat(bqrVsScoChoppyFromParcel.txAbortCount).isEqualTo(bqrp.txAbortCount)
        assertThat(bqrVsScoChoppyFromParcel.lateDispatch).isEqualTo(bqrp.lateDispatch)
        assertThat(bqrVsScoChoppyFromParcel.micIntrMiss).isEqualTo(bqrp.micIntrMiss)
        assertThat(bqrVsScoChoppyFromParcel.lpaIntrMiss).isEqualTo(bqrp.lpaIntrMiss)
        assertThat(bqrVsScoChoppyFromParcel.sprIntrMiss).isEqualTo(bqrp.sprIntrMiss)
        assertThat(bqrVsScoChoppyFromParcel.plcFillCount).isEqualTo(bqrp.plcFillCount)
        assertThat(bqrVsScoChoppyFromParcel.plcDiscardCount).isEqualTo(bqrp.plcDiscardCount)

        assertThat(bqrVsScoChoppyFromParcel.missedInstanceCount).isEqualTo(bqrp.missedInstanceCount)
        assertThat(bqrVsScoChoppyFromParcel.txRetransmitSlotCount)
            .isEqualTo(bqrp.txRetransmitSlotCount)
        assertThat(bqrVsScoChoppyFromParcel.rxRetransmitSlotCount)
            .isEqualTo(bqrp.rxRetransmitSlotCount)
        assertThat(bqrVsScoChoppyFromParcel.goodRxFrameCount).isEqualTo(bqrp.goodRxFrameCount)
        assertThat(bqrVsScoChoppyFromParcel.describeContents()).isEqualTo(0)
    }

    @Test
    fun readWriteBqrConnectFailParcel() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL.toByte()
        assertThat(BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL)
            .isEqualTo(bqrp.qualityReportId.toInt())

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("Connect fail")

        val bqrConnectFail = bqr.bqrEvent as BqrConnectFail
        assertThat(bqrConnectFail).isNotNull()
        val parcel = Parcel.obtain()
        bqrConnectFail.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)

        val bqrConnFailFromParcel = BqrConnectFail.CREATOR.createFromParcel(parcel)

        // BQR VS Connect Fail
        assertThat(bqrConnFailFromParcel).isNotNull()
        assertThat(bqrConnFailFromParcel.failReason).isEqualTo(bqrp.failReason)
        assertThat(bqrConnFailFromParcel.describeContents()).isEqualTo(0)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_BLUETOOTH_QUALITY_REPORT_V8)
    fun bqrLeaChoppy() {
        val bqrp = BqrParameters.getInstance()
        assertThat(bqrp).isNotNull()

        bqrp.qualityReportId = BluetoothQualityReport.QUALITY_REPORT_ID_LEA_CHOPPY.toByte()
        assertThat(bqrp.qualityReportId.toInt())
            .isEqualTo(BluetoothQualityReport.QUALITY_REPORT_ID_LEA_CHOPPY)

        val bqr =
            initBqrCommon(
                bqrp,
                remoteAddress,
                lmpVer,
                lmpSubVer,
                manufacturerId,
                remoteName,
                remoteCoD,
            )

        assertThat(BluetoothQualityReport.qualityReportIdToString(bqr.qualityReportId))
            .isEqualTo("LEA choppy")
    }

    companion object {
        private val TAG = BluetoothQualityReportTest::class.java.simpleName

        private const val remoteAddress = "01:02:03:04:05:06"
        private const val defaultAddress = "00:00:00:00:00:00"
        private const val remoteName = "DeviceName"
        private const val defaultName = ""
        private const val lmpVer = 0
        private const val lmpSubVer = 1
        private const val manufacturerId = 3
        private const val remoteCoD = 4

        /**
         * Get the test object of BluetoothQualityReport based on given Quality Report Id.
         *
         * @param qualityReportId Quality Report Id
         * @return Bluetooth Quality Report object
         */
        @JvmStatic
        fun getBqr(qualityReportId: Int): BluetoothQualityReport {
            val bqrp = BqrParameters.getInstance()
            assertThat(bqrp).isNotNull()

            bqrp.qualityReportId = qualityReportId.toByte()
            assertThat(bqrp.qualityReportId.toInt()).isEqualTo(qualityReportId)
            val bluetoothClass = getBluetoothClassHelper(remoteCoD)

            return BluetoothQualityReport.Builder(bqrp.getByteArray())
                .setRemoteAddress(remoteAddress)
                .setLmpVersion(lmpVer)
                .setLmpSubVersion(lmpSubVer)
                .setManufacturerId(manufacturerId)
                .setRemoteName(remoteName)
                .setBluetoothClass(bluetoothClass)
                .build()
        }

        private fun getBluetoothClassHelper(remoteCoD: Int): BluetoothClass {
            val p = Parcel.obtain()
            p.writeInt(remoteCoD)
            p.setDataPosition(0)
            val bluetoothClass = BluetoothClass.CREATOR.createFromParcel(p)
            p.recycle()
            return bluetoothClass
        }
    }

    private class BqrParameters private constructor() {
        // BQR Common
        var qualityReportId: Byte = 1
        var packetType: Byte = 2
        var connectionHandle: Short = 3
        var connectionRole: Byte = 0 // Central
        val connectionRoleCentral = "Central"
        var txPowerLevel: Byte = 5
        var rssi: Byte = 6
        var snr: Byte = 7
        var unusedAfhChannelCount: Byte = 8
        var afhSelectUnidealChannelCount: Byte = 9
        var lsto: Short = 10
        var piconetClock: Int = 11
        var retransmissionCount: Int = 12
        var noRxCount: Int = 13
        var nakCount: Int = 14
        var lastTxAckTimestamp: Int = 15
        var flowOffCount: Int = 16
        var lastFlowOnTimestamp: Int = 17
        var overflowCount: Int = 18
        var underflowCount: Int = 19
        val addressStr = "01:02:03:04:05:06"
        val address = byteArrayOf(6, 5, 4, 3, 2, 1)
        var calFailedItemCount: Byte = 50

        var txTotalPackets = 20
        var txUnackPackets = 21
        var txFlushPackets = 22
        var txLastSubeventPackets = 23
        var crcErrorPackets = 24
        var rxDupPackets = 25
        var rxUnRecvPackets = 26
        var coexInfoMask: Short = 1

        // BQR VS LSTO
        var connState: Byte = 0x89.toByte()
        var basebandStats = 21
        var slotsUsed = 22
        var cxmDenials: Short = 23
        var txSkipped: Short = 24
        var rfLoss: Short = 25
        var nativeClock = 26
        var lastTxAckTimestampLsto = 27

        // BQR VS A2DP Choppy
        var arrivalTime = 28
        var scheduleTime = 29
        var glitchCountA2dp: Short = 30
        var txCxmDenialsA2dp: Short = 31
        var rxCxmDenialsA2dp: Short = 32
        var aclTxQueueLength: Byte = 33
        var linkQuality: Byte = 3

        // BQR VS SCO Choppy
        var glitchCountSco: Short = 35
        var intervalEsco: Byte = 36
        var windowEsco: Byte = 37
        var airFormat: Byte = 2
        var instanceCount: Short = 39
        var txCxmDenialsSco: Short = 40
        var rxCxmDenialsSco: Short = 41
        var txAbortCount: Short = 42
        var lateDispatch: Short = 43
        var micIntrMiss: Short = 44
        var lpaIntrMiss: Short = 45
        var sprIntrMiss: Short = 46
        var plcFillCount: Short = 47
        var plcDiscardCount: Short = 51
        var missedInstanceCount: Short = 52
        var txRetransmitSlotCount: Short = 53
        var rxRetransmitSlotCount: Short = 54
        var goodRxFrameCount: Short = 55

        // BQR VS Connect Fail
        var failReason: Byte = 0x3a

        // BQR Energy Monitor
        var avgCurrentConsume: Short = 56
        var idleTotalTime = 57
        var idleStateEnterCount = 58
        var activeTotalTime = 59
        var activeStateEnterCount = 60
        var bredrTxTotalTime = 61
        var bredrTxStateEnterCount = 62
        var bredrTxAvgPowerLevel: Byte = 63
        var bredrRxTotalTime = 64
        var bredrRxStateEnterCount = 65
        var leTxTotalTime = 66
        var leTxStateEnterCount = 67
        var leTxAvgPowerLevel: Byte = 68
        var leRxTotalTime = 69
        var leRxStateEnterCount = 70
        var reportTotalTime = 71
        var rxActiveOneChainTime = 72
        var rxActiveTwoChainTime = 73
        var txiPaActiveOneChainTime = 74
        var txiPaActiveTwoChainTime = 75
        var txePaActiveOneChainTime = 76
        var txePaActiveTwoChainTime = 77

        // BQR Rf Stats
        var extensionInfo: Byte = 78
        var reportTimePeriod = 79
        var txPoweriPaBf = 80
        var txPowerePaBf = 81
        var txPoweriPaDiv = 82
        var txPowerePaDiv = 83
        var rssiChainOver50 = 84
        var rssiChain50To55 = 85
        var rssiChain55To60 = 86
        var rssiChain60To65 = 87
        var rssiChain65To70 = 88
        var rssiChain70To75 = 89
        var rssiChain75To80 = 90
        var rssiChain80To85 = 91
        var rssiChain85To90 = 92
        var rssiChainUnder90 = 93
        var rssiDeltaUnder2 = 94
        var rssiDelta2To5 = 95
        var rssiDelta5To8 = 96
        var rssiDelta8To11 = 97
        var rssiDeltaOver11 = 98

        fun getByteArray(): ByteArray {
            val ba: ByteBuffer
            val addrBuff = ByteBuffer.wrap(address, 0, address.size)

            ba =
                when (qualityReportId.toInt()) {
                    BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR ->
                        ByteBuffer.allocate(bqrCommonSize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO ->
                        ByteBuffer.allocate(bqrCommonSize + bqrVsLstoSize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY ->
                        ByteBuffer.allocate(bqrCommonSize + bqrVsA2dpChoppySize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY ->
                        ByteBuffer.allocate(bqrCommonSize + bqrVsScoChoppySize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL ->
                        ByteBuffer.allocate(bqrCommonSize + bqrConnectFailSize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR ->
                        ByteBuffer.allocate(1 + bqrEnergyMonitorSize)
                    BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS ->
                        ByteBuffer.allocate(1 + bqrRfStatsSize)
                    else -> ByteBuffer.allocate(bqrCommonSize)
                }

            ba.order(ByteOrder.LITTLE_ENDIAN)

            ba.put(qualityReportId)

            if (
                qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR.toByte()
            ) {
                ba.putShort(avgCurrentConsume)
                ba.putInt(idleTotalTime)
                ba.putInt(idleStateEnterCount)
                ba.putInt(activeTotalTime)
                ba.putInt(activeStateEnterCount)
                ba.putInt(bredrTxTotalTime)
                ba.putInt(bredrTxStateEnterCount)
                ba.put(bredrTxAvgPowerLevel)
                ba.putInt(bredrRxTotalTime)
                ba.putInt(bredrRxStateEnterCount)
                ba.putInt(leTxTotalTime)
                ba.putInt(leTxStateEnterCount)
                ba.put(leTxAvgPowerLevel)
                ba.putInt(leRxTotalTime)
                ba.putInt(leRxStateEnterCount)
                ba.putInt(reportTotalTime)
                ba.putInt(rxActiveOneChainTime)
                ba.putInt(rxActiveTwoChainTime)
                ba.putInt(txiPaActiveOneChainTime)
                ba.putInt(txiPaActiveTwoChainTime)
                ba.putInt(txePaActiveOneChainTime)
                ba.putInt(txePaActiveTwoChainTime)
            } else if (
                qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS.toByte()
            ) {
                ba.put(extensionInfo)
                ba.putInt(reportTimePeriod)
                ba.putInt(txPoweriPaBf)
                ba.putInt(txPowerePaBf)
                ba.putInt(txPoweriPaDiv)
                ba.putInt(txPowerePaDiv)
                ba.putInt(rssiChainOver50)
                ba.putInt(rssiChain50To55)
                ba.putInt(rssiChain55To60)
                ba.putInt(rssiChain60To65)
                ba.putInt(rssiChain65To70)
                ba.putInt(rssiChain70To75)
                ba.putInt(rssiChain75To80)
                ba.putInt(rssiChain80To85)
                ba.putInt(rssiChain85To90)
                ba.putInt(rssiChainUnder90)
                ba.putInt(rssiDeltaUnder2)
                ba.putInt(rssiDelta2To5)
                ba.putInt(rssiDelta5To8)
                ba.putInt(rssiDelta8To11)
                ba.putInt(rssiDeltaOver11)
            } else {
                ba.put(packetType)
                ba.putShort(connectionHandle)
                ba.put(connectionRole)
                ba.put(txPowerLevel)
                ba.put(rssi)
                ba.put(snr)
                ba.put(unusedAfhChannelCount)
                ba.put(afhSelectUnidealChannelCount)
                ba.putShort(lsto)
                ba.putInt(piconetClock)
                ba.putInt(retransmissionCount)
                ba.putInt(noRxCount)
                ba.putInt(nakCount)
                ba.putInt(lastTxAckTimestamp)
                ba.putInt(flowOffCount)
                ba.putInt(lastFlowOnTimestamp)
                ba.putInt(overflowCount)
                ba.putInt(underflowCount)
                ba.put(addrBuff)
                ba.put(calFailedItemCount)
                ba.putInt(txTotalPackets)
                ba.putInt(txUnackPackets)
                ba.putInt(txFlushPackets)
                ba.putInt(txLastSubeventPackets)
                ba.putInt(crcErrorPackets)
                ba.putInt(rxDupPackets)
                ba.putInt(rxUnRecvPackets)
                ba.putShort(coexInfoMask)

                if (
                    qualityReportId ==
                        BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO.toByte()
                ) {
                    ba.put(connState)
                    ba.putInt(basebandStats)
                    ba.putInt(slotsUsed)
                    ba.putShort(cxmDenials)
                    ba.putShort(txSkipped)
                    ba.putShort(rfLoss)
                    ba.putInt(nativeClock)
                    ba.putInt(lastTxAckTimestampLsto)
                } else if (
                    qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY.toByte()
                ) {
                    ba.putInt(arrivalTime)
                    ba.putInt(scheduleTime)
                    ba.putShort(glitchCountA2dp)
                    ba.putShort(txCxmDenialsA2dp)
                    ba.putShort(rxCxmDenialsA2dp)
                    ba.put(aclTxQueueLength)
                    ba.put(linkQuality)
                } else if (
                    qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY.toByte()
                ) {
                    ba.putShort(glitchCountSco)
                    ba.put(intervalEsco)
                    ba.put(windowEsco)
                    ba.put(airFormat)
                    ba.putShort(instanceCount)
                    ba.putShort(txCxmDenialsSco)
                    ba.putShort(rxCxmDenialsSco)
                    ba.putShort(txAbortCount)
                    ba.putShort(lateDispatch)
                    ba.putShort(micIntrMiss)
                    ba.putShort(lpaIntrMiss)
                    ba.putShort(sprIntrMiss)
                    ba.putShort(plcFillCount)
                    ba.putShort(plcDiscardCount)
                    ba.putShort(missedInstanceCount)
                    ba.putShort(txRetransmitSlotCount)
                    ba.putShort(rxRetransmitSlotCount)
                    ba.putShort(goodRxFrameCount)
                } else if (
                    qualityReportId == BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL.toByte()
                ) {
                    ba.put(failReason)
                }
            }
            return ba.array()
        }

        companion object {
            private var instance: BqrParameters? = null

            const val bqrCommonSize = 85
            const val bqrVsLstoSize = 23
            const val bqrVsA2dpChoppySize = 16
            const val bqrVsScoChoppySize = 33
            const val bqrConnectFailSize = 1
            const val bqrEnergyMonitorSize = 81
            const val bqrRfStatsSize = 82

            var qualityReportIdArray =
                intArrayOf(
                    BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR,
                    BluetoothQualityReport.QUALITY_REPORT_ID_APPROACH_LSTO,
                    BluetoothQualityReport.QUALITY_REPORT_ID_A2DP_CHOPPY,
                    BluetoothQualityReport.QUALITY_REPORT_ID_SCO_CHOPPY,
                    BluetoothQualityReport.QUALITY_REPORT_ID_CONN_FAIL,
                    BluetoothQualityReport.QUALITY_REPORT_ID_ENERGY_MONITOR,
                    BluetoothQualityReport.QUALITY_REPORT_ID_RF_STATS,
                )

            init {
                if (Flags.bluetoothQualityReportV8()) {
                    qualityReportIdArray =
                        qualityReportIdArray.copyOf(qualityReportIdArray.size + 1)
                    qualityReportIdArray[qualityReportIdArray.size - 1] =
                        BluetoothQualityReport.QUALITY_REPORT_ID_LEA_CHOPPY
                }
            }

            fun getInstance(): BqrParameters {
                if (instance == null) {
                    instance = BqrParameters()
                }
                return instance!!
            }
        }
    }
}
