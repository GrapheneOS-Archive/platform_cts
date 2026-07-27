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

#include <binder/ProcessState.h>
#include <gui/BufferItemConsumer.h>
#include <gui/BufferQueue.h>
#include <gui/IGraphicBufferConsumer.h>
#include <gui/IGraphicBufferProducer.h>
#include <gui/Surface.h>
#include <android/gui/IBLASTBufferQueue.h>
#include <ui/Fence.h>
#include <ui/GraphicBuffer.h>
#include <ui/PixelFormat.h>
#include <system/window.h>

// We need to include the internal header. We will configure Android.bp to allow this.
#include <device3/Camera3StreamSplitter.h>

using namespace android;

class BadGraphicBufferProducer : public BnGraphicBufferProducer {
  public:
    BadGraphicBufferProducer(const sp<IGraphicBufferProducer>& parent) : mParent(parent) {}

    virtual status_t requestBuffer(int slot, sp<GraphicBuffer>* buf) override {
        return mParent->requestBuffer(slot, buf);
    }

    virtual status_t setMaxDequeuedBufferCount(int maxDequeuedBuffers) override {
        return mParent->setMaxDequeuedBufferCount(maxDequeuedBuffers);
    }

    virtual status_t setAsyncMode(bool async) override {
        return mParent->setAsyncMode(async);
    }

    virtual status_t dequeueBuffer(int* slot, sp<Fence>* fence, uint32_t w, uint32_t h,
                                   PixelFormat format, uint64_t usage, uint64_t* outBufferAge,
                                   FrameEventHistoryDelta* outTimestamps) override {
        auto ret = mParent->dequeueBuffer(slot, fence, w, h, format, usage, outBufferAge,
                                          outTimestamps);
        *slot = 3000; // Bad slot that goes out of bounds
        return ret;
    }

    virtual status_t detachBuffer(int slot) override {
        return mParent->detachBuffer(slot);
    }

    virtual status_t detachNextBuffer(sp<GraphicBuffer>* outBuffer, sp<Fence>* outFence) override {
        return mParent->detachNextBuffer(outBuffer, outFence);
    }

    virtual status_t attachBuffer(int* outSlot, const sp<GraphicBuffer>& buffer) override {
        return mParent->attachBuffer(outSlot, buffer);
    }

    virtual status_t queueBuffer(int slot, const QueueBufferInput& input,
                                 QueueBufferOutput* output) override {
        return mParent->queueBuffer(slot, input, output);
    }

    virtual status_t cancelBuffer(int slot, const sp<Fence>& fence) override {
        return mParent->cancelBuffer(slot, fence);
    }

    virtual int query(int what, int* value) override {
        return mParent->query(what, value);
    }

    virtual status_t connect(const sp<IProducerListener>& listener, int api,
                             bool producerControlledByApp, QueueBufferOutput* output) override {
        return mParent->connect(listener, api, producerControlledByApp, output);
    }

    virtual status_t disconnect(int api, DisconnectMode mode = DisconnectMode::Api) override {
        return mParent->disconnect(api, mode);
    }

    virtual status_t setSidebandStream(const sp<NativeHandle>& stream) override {
        return mParent->setSidebandStream(stream);
    }

    virtual void allocateBuffers(uint32_t width, uint32_t height,
                                 PixelFormat format, uint64_t usage) override {
        mParent->allocateBuffers(width, height, format, usage);
    }

    virtual status_t allowAllocation(bool allow) override {
        return mParent->allowAllocation(allow);
    }

    virtual status_t setGenerationNumber(uint32_t generationNumber) override {
        return mParent->setGenerationNumber(generationNumber);
    }

    virtual String8 getConsumerName() const override {
        return mParent->getConsumerName();
    }

    virtual status_t setSharedBufferMode(bool sharedBufferMode) override {
        return mParent->setSharedBufferMode(sharedBufferMode);
    }

    virtual status_t setAutoRefresh(bool autoRefresh) override {
        return mParent->setAutoRefresh(autoRefresh);
    }

    virtual status_t setDequeueTimeout(nsecs_t timeout) override {
        return mParent->setDequeueTimeout(timeout);
    }

    virtual status_t getLastQueuedBuffer(sp<GraphicBuffer>* outBuffer,
                                         sp<Fence>* outFence,
                                         float outTransformMatrix[16]) override {
        return mParent->getLastQueuedBuffer(outBuffer, outFence, outTransformMatrix);
    }

    virtual status_t getUniqueId(uint64_t* outId) const override {
        return mParent->getUniqueId(outId);
    }

    virtual status_t getConsumerUsage(uint64_t* outUsage) const override {
        return mParent->getConsumerUsage(outUsage);
    }

    virtual status_t getConfigForSurface(SurfaceConfig* outConfig) override {
        return mParent->getConfigForSurface(outConfig);
    }

    virtual status_t extendSlotCount(int size) override {
        return mParent->extendSlotCount(size);
    }

    virtual status_t setLegacyBufferDrop(bool drop) override {
        return mParent->setLegacyBufferDrop(drop);
    }

    virtual status_t getLastQueuedBuffer(sp<GraphicBuffer>* outBuffer, sp<Fence>* outFence,
                                         Rect* outRect, uint32_t* outTransform) override {
        return mParent->getLastQueuedBuffer(outBuffer, outFence, outRect, outTransform);
    }

    virtual void getFrameTimestamps(FrameEventHistoryDelta* outDelta) override {
        mParent->getFrameTimestamps(outDelta);
    }

    virtual status_t setAutoPrerotation(bool autoPrerotation) override {
        return mParent->setAutoPrerotation(autoPrerotation);
    }

    virtual status_t setFrameRate(float frameRate, int8_t compatibility,
                                  int8_t changeFrameRateStrategy) override {
        return mParent->setFrameRate(frameRate, compatibility, changeFrameRateStrategy);
    }

    virtual status_t setProducerThrottlingEnabled(bool enabled) override {
        return mParent->setProducerThrottlingEnabled(enabled);
    }

    virtual status_t isProducerThrottlingEnabled(bool* outEnabled) const override {
        return mParent->isProducerThrottlingEnabled(outEnabled);
    }

    virtual sp<gui::IBLASTBufferQueue> getBLASTBufferQueue() const override {
        return mParent->getBLASTBufferQueue();
    }

    virtual status_t setPresentMode(int32_t mode) override {
        return mParent->setPresentMode(mode);
    }

    virtual status_t requestBuffers(const std::vector<int32_t>& slots,
                                    std::vector<RequestBufferOutput>* outputs) override {
        return mParent->requestBuffers(slots, outputs);
    }

    virtual status_t dequeueBuffers(const std::vector<DequeueBufferInput>& inputs,
                                    std::vector<DequeueBufferOutput>* outputs) override {
        return mParent->dequeueBuffers(inputs, outputs);
    }

    virtual status_t detachBuffers(const std::vector<int32_t>& slots,
                                   std::vector<status_t>* results) override {
        return mParent->detachBuffers(slots, results);
    }

    virtual status_t attachBuffers(const std::vector<sp<GraphicBuffer>>& buffers,
                                   std::vector<AttachBufferOutput>* outputs) override {
        return mParent->attachBuffers(buffers, outputs);
    }

    virtual status_t queueBuffers(const std::vector<QueueBufferInput>& inputs,
                                  std::vector<QueueBufferOutput>* outputs) override {
        return mParent->queueBuffers(inputs, outputs);
    }

    virtual status_t cancelBuffers(const std::vector<CancelBufferInput>& inputs,
                                   std::vector<status_t>* results) override {
        return mParent->cancelBuffers(inputs, results);
    }

    virtual status_t query(const std::vector<int32_t>& inputs,
                           std::vector<QueryOutput>* outputs) override {
        return mParent->query(inputs, outputs);
    }

  private:
    sp<IGraphicBufferProducer> mParent;
};

class BadConsumerSurface : public Surface {
  public:
    BadConsumerSurface(const sp<IGraphicBufferProducer>& bufferProducer)
          : Surface(sp<BadGraphicBufferProducer>::make(bufferProducer)) {}
};

class TestConsumerListener : public BufferItemConsumer::FrameAvailableListener {
  public:
    TestConsumerListener(const wp<BufferItemConsumer>& consumer) : mConsumer(consumer) {}

    virtual void onFrameAvailable(const BufferItem&) {
        sp<BufferItemConsumer> consumer = mConsumer.promote();
        if (consumer == nullptr) return;

        BufferItem item;
        if (consumer->acquireBuffer(&item, 0) == OK) {
            consumer->releaseBuffer(item, Fence::NO_FENCE);
        }
    }
    virtual void onFrameReplaced(const BufferItem&) {}
    virtual void onFrameDequeued(const uint64_t) {}
    virtual void onFrameCancelled(const uint64_t) {}
    virtual void onFrameDetached(const uint64_t) {}

    wp<BufferItemConsumer> mConsumer;
};

class TestSurfaceListener : public SurfaceListener {
public:
  virtual void onBufferReleased() override { mNumBuffersReleased++; }
  virtual bool needsReleaseNotify() { return true; }
  virtual void onBufferDetached(uint64_t) override {}
  virtual void onBuffersDiscarded(const std::vector<sp<GraphicBuffer>>&,
                                  const std::vector<uint64_t>&) override {};
  uint32_t mNumBuffersReleased = 0;
};

int main() {
    ProcessState::self()->startThreadPool();

    uint64_t kConsumerUsage = AHARDWAREBUFFER_USAGE_CAMERA_READ;
    uint64_t kProducerUsage = AHARDWAREBUFFER_USAGE_CAMERA_READ;
    size_t kHalMaxBuffers = 3;
    uint32_t kWidth = 640;
    uint32_t kHeight = 480;
    PixelFormat kFormat = HAL_PIXEL_FORMAT_YCBCR_420_888;
    int64_t kDynamicRangeProfile = 0;

    sp<Camera3StreamSplitter> splitter = sp<Camera3StreamSplitter>::make();

    // Set up output consumers:
    constexpr auto kSurfaceId1 = 1;
    sp<BufferItemConsumer> bufferItemConsumer1;
    sp<Surface> surface1;
    std::tie(bufferItemConsumer1, surface1) = BufferItemConsumer::create(kConsumerUsage);
    sp<TestConsumerListener> consumerListener1 =
        sp<TestConsumerListener>::make(bufferItemConsumer1);
    bufferItemConsumer1->setFrameAvailableListener(consumerListener1);

    constexpr auto kSurfaceId2 = 2;
    sp<IGraphicBufferProducer> producer;
    sp<IGraphicBufferConsumer> consumer;
    BufferQueue::createBufferQueue(&producer, &consumer);
    sp<BufferItemConsumer> bufferItemConsumer2 =
        sp<BufferItemConsumer>::make(consumer, kConsumerUsage, kHalMaxBuffers);
    sp<TestConsumerListener> consumerListener2 =
        sp<TestConsumerListener>::make(bufferItemConsumer2);
    bufferItemConsumer2->setFrameAvailableListener(consumerListener2);

    sp<Surface> surface2 = sp<BadConsumerSurface>::make(producer);

    // Connect it to the splitter, get the input surface:
    sp<Surface> inputSurface;
    status_t res = splitter->connect({{kSurfaceId1, surface1}, {kSurfaceId2, surface2}},
                                     kConsumerUsage, kProducerUsage, kHalMaxBuffers, kWidth,
                                     kHeight, kFormat, &inputSurface, kDynamicRangeProfile);
    if (res != OK) {
        return 0;
    }

    auto listener = sp<TestSurfaceListener>::make();
    res = inputSurface->connect(NATIVE_WINDOW_API_CAMERA, listener, false);
    if (res != OK) {
        ALOGE("%s: Failed to connect to input surface!", __FUNCTION__);
        return 0;
    }
    inputSurface->allowAllocation(false);

    // Create a buffer to use:
    sp<GraphicBuffer> singleBuffer = new GraphicBuffer(kWidth, kHeight, kFormat, kProducerUsage);
    if (singleBuffer == nullptr) {
        return 0;
    }
    splitter->attachBufferToOutputs(singleBuffer->getNativeBuffer(), {kSurfaceId1, kSurfaceId2});

    // Verify that when we attach the buffer, it's processed:
    inputSurface->attachBuffer(singleBuffer->getNativeBuffer());
    ANativeWindow_queueBuffer(inputSurface.get(), singleBuffer->getNativeBuffer(), -1);

    // Give some time for async thread to process and potentially crash
    sleep(2);

    return 0;
}
