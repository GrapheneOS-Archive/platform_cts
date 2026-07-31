/*
 * Copyright 2026 The Android Open Source Project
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
/* JS for Camera ITS Report */

let currentImagesList = [];
let currentActiveImageIndex = -1;

function switchCamera(camId) {
    document.querySelectorAll('.camera-container').forEach(c => c.style.display = 'none');
    const activeContainer = document.getElementById(`camera-container-${camId}`);
    if (activeContainer) {
        activeContainer.style.display = 'block';
    }
}

function selectTest(camId, sceneName, className) {
    const cameraContainer = document.getElementById(`camera-container-${camId}`);
    if (!cameraContainer) return;

    cameraContainer.querySelectorAll('.test-nav-item').forEach(i => i.classList.remove('active'));
    document.querySelectorAll('.test-detail-container').forEach(c => c.classList.remove('active'));

    const navItem = cameraContainer.querySelector(`#nav-${sceneName}-${className}`);
    const details = document.getElementById(`details-${camId}-${sceneName}-${className}`);

    if (navItem) navItem.classList.add('active');
    if (details) {
        details.classList.add('active');
        // Initialize all log viewers in this test to make tab switching and Ctrl+F work instantly
        details.querySelectorAll('.log-tab-content').forEach(initLogViewer);
    }
}

function openModal(imgElement) {
    const gallery = imgElement.closest('.gallery-grid');
    currentImagesList = Array.from(gallery.querySelectorAll('.gallery-img')).map(img => ({
        src: img.src,
        filename: img.alt
    }));
    currentActiveImageIndex = currentImagesList.findIndex(img => img.src === imgElement.src);

    const modal = document.getElementById('image-modal');
    modal.style.display = 'flex';
    document.getElementById('modal-img').src = imgElement.src;
    document.getElementById('modal-caption').textContent = imgElement.alt;
    document.getElementById('modal-download').href = imgElement.src;
    document.getElementById('modal-download').download = imgElement.alt;

    updateModalNavigationArrows();
}

function closeModal() {
    document.getElementById('image-modal').style.display = 'none';
}

function navigateModal(direction) {
    if (currentImagesList.length <= 1) return;
    let newIndex = currentActiveImageIndex + direction;
    if (newIndex < 0) newIndex = currentImagesList.length - 1;
    if (newIndex >= currentImagesList.length) newIndex = 0;

    currentActiveImageIndex = newIndex;
    const imgObj = currentImagesList[newIndex];
    document.getElementById('modal-img').src = imgObj.src;
    document.getElementById('modal-caption').textContent = imgObj.filename;
    document.getElementById('modal-download').href = imgObj.src;
    document.getElementById('modal-download').download = imgObj.filename;
}

function updateModalNavigationArrows() {
    const prev = document.querySelector('.prev-arrow');
    const next = document.querySelector('.next-arrow');
    if (currentImagesList.length <= 1) {
        prev.style.display = 'none';
        next.style.display = 'none';
    } else {
        prev.style.display = 'block';
        next.style.display = 'block';
    }
}

function initLogViewer(container) {
    if (!container) return;
    if (container.dataset.initialized === 'true') return;

    const rawPre = container.querySelector('.log-full');
    const viewerPre = container.querySelector('.log-viewer-box');
    const warningBanner = container.querySelector('.log-warning-banner');
    const lineInfo = container.querySelector('.log-line-info');

    if (!rawPre || !viewerPre) return;

    const content = rawPre.textContent;
    const lines = content.split('\n');
    const totalLines = lines.length;

    if (totalLines > 2000) {
        if (warningBanner) warningBanner.style.display = 'flex';
        viewerPre.textContent = lines.slice(-2000).join('\n');
        if (lineInfo) {
            lineInfo.textContent = `Showing last 2000 of ${totalLines} lines`;
        }
    } else {
        if (warningBanner) warningBanner.style.display = 'none';
        viewerPre.textContent = content;
        if (lineInfo) {
            lineInfo.textContent = `Total ${totalLines} lines`;
        }
    }
    viewerPre.style.display = 'block';
    container.dataset.initialized = 'true';
}

function switchLogTab(btn, tabId) {
    const card = btn.closest('.card');
    card.querySelectorAll('.log-tab-btn').forEach(b => b.classList.remove('active'));
    card.querySelectorAll('.log-tab-content').forEach(c => c.style.display = 'none');
    card.querySelectorAll('.log-controls').forEach(c => c.style.display = 'none');

    btn.classList.add('active');
    const content = card.querySelector(`#log-content-${tabId}`);
    if (content) {
        content.style.display = 'block';
        initLogViewer(content);
    }

    const controls = card.querySelector(`.log-controls[data-tab-id="${tabId}"]`);
    if (controls) controls.style.display = 'flex';
}

function loadFullLog(btn) {
    const container = btn.closest('.log-tab-content');
    const viewer = container.querySelector('.log-viewer-box');
    const fullLog = container.querySelector('.log-full');
    const lineInfo = container.querySelector('.log-line-info');
    if (viewer && fullLog) {
        viewer.textContent = fullLog.textContent;
        btn.closest('.log-warning-banner').style.display = 'none';
        if (lineInfo) {
            const totalLines = fullLog.textContent.split('\n').length;
            lineInfo.textContent = `Total ${totalLines} lines`;
        }
        // Clear cached rawText so search uses the full log
        delete container.dataset.rawText;
    }
}

function searchInLog(input) {
    const container = input.closest('.log-tab-content');
    const viewer = container.querySelector('.log-viewer-box');
    if (!viewer) return;

    const query = input.value.trim();
    const fullLog = container.querySelector('.log-full');

    let rawText = container.dataset.rawText;
    if (!rawText) {
        rawText = viewer.textContent;
        container.dataset.rawText = rawText;
    }

    if (!query) {
        viewer.textContent = rawText;
        return;
    }

    const escapedText = escapeHtml(rawText);
    const escapedQuery = escapeHtml(query);

    try {
        const regex = new RegExp(`(${escapedQuery.replace(/[-\/\\^$*+?.()|\[\]{}]/g, '\\$&')})`, 'gi');
        const highlighted = escapedText.replace(regex, '<mark>$1</mark>');
        viewer.innerHTML = highlighted;

        const firstMatch = viewer.querySelector('mark');
        if (firstMatch) {
            firstMatch.scrollIntoView({ block: 'center', behavior: 'smooth' });
        }
    } catch (e) {
        viewer.textContent = rawText;
    }
}

function escapeHtml(text) {
    if (!text) return "";
    return text
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#039;");
}

window.addEventListener('click', (e) => {
    const modal = document.getElementById('image-modal');
    if (e.target === modal) {
        closeModal();
    }
});

window.addEventListener('keydown', (e) => {
    const modal = document.getElementById('image-modal');
    if (modal && modal.style.display === "flex") {
        if (e.key === "ArrowLeft") {
            navigateModal(-1);
        } else if (e.key === "ArrowRight") {
            navigateModal(1);
        } else if (e.key === "Escape") {
            closeModal();
        }
    }
});

