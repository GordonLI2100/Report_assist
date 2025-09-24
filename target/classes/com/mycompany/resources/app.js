// Two-stage request workflow implementation
const chatWindow = document.getElementById('chatWindow');
const chatLauncher = document.getElementById('chatLauncher');
const resetButton = document.getElementById('resetButton');
const reportFrame = document.getElementById('reportFrame');
const requestInput = document.getElementById('requestInput');
const chatHeader = document.querySelector('.chat-header');
const submitRequestButton = document.getElementById('submitRequestButton');
const proceedButton = document.getElementById('proceedButton');
const editRequestButton = document.getElementById('editRequestButton');
const cancelSummaryButton = document.getElementById('cancelSummaryButton');
const workflowStatus = document.getElementById('workflowStatus');
const summarySection = document.getElementById('summarySection');
const summaryOutput = document.getElementById('summaryOutput');
const executionSection = document.getElementById('executionSection');
const scriptOutput = document.getElementById('scriptOutput');
const executionLog = document.getElementById('executionLog');
const connectionStatus = document.getElementById('connection-status');

const reportFrameBaseSrc = reportFrame ? (reportFrame.dataset.baseSrc || reportFrame.getAttribute('src')) : null;
if (reportFrame && reportFrameBaseSrc) {
    reportFrame.dataset.baseSrc = reportFrameBaseSrc;
}

const SCRIPT_REFRESH_INTERVAL_MS = 50000;

let latestRequest = '';
let latestSummary = '';
let lastGeneratedScript = '';
let isChatOpen = false;
let isSubmitting = false;
let isExecuting = false;
let isDraggingWindow = false;
let dragOffsetX = 0;
let dragOffsetY = 0;
let dragPointerId = null;
let hasManualPosition = false;
let reportResizeObserver = null;

let lastScriptTimestamp = 0;
let scriptPollingHandle = null;

document.addEventListener('DOMContentLoaded', () => {
    document.body.setAttribute('data-theme', 'light');
    ensureChatClosed();
    initializeWorkflowEventListeners();
    initializeReportFrameSizing();
    updateConnectionStatus();
    refreshGeneratedScriptIfPresent();
    startScriptPolling();
});

function initializeWorkflowEventListeners() {
    if (submitRequestButton) {
        submitRequestButton.addEventListener('click', handleSubmitRequest);
    }
    if (proceedButton) {
        proceedButton.addEventListener('click', handleProceedWithModification);
    }
    if (editRequestButton) {
        editRequestButton.addEventListener('click', handleEditRequest);
    }
    if (cancelSummaryButton) {
        cancelSummaryButton.addEventListener('click', resetSummaryStage);
    }
    if (resetButton) {
        resetButton.addEventListener('click', resetWorkflow);
    }
    if (chatLauncher) {
        chatLauncher.addEventListener('click', toggleChatWindow);
    }
    if (chatHeader) {
        chatHeader.addEventListener('pointerdown', beginChatDrag);
    }
    document.addEventListener('pointermove', handleChatDrag);
    document.addEventListener('pointerup', endChatDrag);
    document.addEventListener('pointercancel', endChatDrag);
    document.addEventListener('keydown', (event) => {
        if (event.key === 'Escape' && isChatOpen) {
            closeChatWindow();
        }
    });
    if (requestInput) {
        requestInput.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' && event.metaKey) {
                event.preventDefault();
                handleSubmitRequest();
            }
        });
        requestInput.addEventListener('input', autoSizeTextarea);
        autoSizeTextarea.call(requestInput);
    }

    const executeButton = document.getElementById('executeScriptButton');
    if (executeButton) {
        executeButton.addEventListener('click', () => {
            if (!lastGeneratedScript || executeButton.disabled) {
                return;
            }
            executeGeneratedScriptWithButton(lastGeneratedScript);
        });
    }
}

function handleSubmitRequest() {
    if (isSubmitting || !requestInput) {
        return;
    }
    const message = requestInput.value.trim();
    if (!message) {
        setWorkflowStatus('Please describe your desired modification first.', 'warning');
        return;
    }

    latestRequest = message;
    latestSummary = '';
    lastGeneratedScript = '';
    isSubmitting = true;
    setWorkflowStatus('Generating a concise plan...', 'info');
    updateButtonState();
    summarySection.hidden = true;
    executionSection.hidden = true;
    executionLog.innerHTML = '';
    disableExecuteButton();

    sendStageRequest('summary', message)
        .then(summaryText => {
            latestSummary = summaryText;
            renderSummary(summaryText);
            setWorkflowStatus('Review the summary and confirm to proceed.', 'success');
        })
        .catch(error => {
            console.error('Summary request failed:', error);
            setWorkflowStatus(`Unable to generate summary: ${error.message}`, 'error');
        })
        .finally(() => {
            isSubmitting = false;
            updateButtonState();
        });
}

function handleProceedWithModification() {
    if (isExecuting || !latestSummary) {
        setWorkflowStatus('Generate and review a summary before proceeding.', 'warning');
        return;
    }
    isExecuting = true;
    setWorkflowStatus('Requesting R script from Gemini...', 'info');
    updateButtonState();
    executionSection.hidden = true;
    executionLog.innerHTML = '';

    sendStageRequest('code', latestRequest, latestSummary)
        .then(scriptText => {
            lastGeneratedScript = scriptText;
            renderScript(scriptText);
            setWorkflowStatus('R script generated. Review and click Execute to run.', 'info');
            return refreshGeneratedScriptIfPresent();
        })
        .catch(error => {
            console.error('Script generation failed:', error);
            setWorkflowStatus(`Unable to generate script: ${error.message}`, 'error');
        })
        .finally(() => {
            isExecuting = false;
            updateButtonState();
        });
}

function handleEditRequest() {
    if (!requestInput) return;
    requestInput.focus();
    requestInput.select();
    summarySection.hidden = true;
    executionSection.hidden = true;
    setWorkflowStatus('Edit your request and submit again.', 'info');
}

function resetSummaryStage() {
    summarySection.hidden = true;
    executionSection.hidden = true;
    summaryOutput.innerHTML = '';
    executionLog.innerHTML = '';
    latestSummary = '';
    lastGeneratedScript = '';
    setWorkflowStatus('Summary cleared. Update your request if needed.', 'info');
    disableExecuteButton();
}

async function resetWorkflow() {
    if (isSubmitting || isExecuting) {
        return;
    }
    try {
        const response = await fetch('/api/reset', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            }
        });
        if (!response.ok) {
            throw new Error(`Reset failed (status ${response.status})`);
        }
        requestInput.value = '';
        latestRequest = '';
        resetSummaryStage();
        hideConnectionError();
        setWorkflowStatus('Assistant reset.', 'success');
    } catch (error) {
        console.error('Error resetting workflow:', error);
        setWorkflowStatus(`Error resetting assistant: ${error.message}`, 'error');
        showConnectionError();
    }
}

function renderSummary(summaryText) {
    if (!summaryOutput) return;
    summaryOutput.innerHTML = summaryText ? marked.parse(summaryText) : '<em>No summary returned.</em>';
    summarySection.hidden = false;
}

function renderScript(scriptText) {
    const scriptOutputElement = document.getElementById('scriptOutput');
    if (!scriptOutputElement) return;
    const textToRender = scriptText?.trim() || lastGeneratedScript;

    if (textToRender) {
        lastGeneratedScript = textToRender;
        scriptOutputElement.textContent = textToRender;
        scriptOutputElement.className = 'language-r';
        if (executionSection) {
            executionSection.hidden = false;
        }
        enableExecuteButton();
    } else {
        scriptOutputElement.textContent = '# No script returned';
        scriptOutputElement.className = '';
        disableExecuteButton();
    }
}

function renderExecutionLog(result) {
    if (!executionLog) return;
    if (!result) {
        executionLog.innerHTML = '';
        return;
    }
    const outputHtml = result.output ? `<pre>${escapeHtml(result.output)}</pre>` : '';
    const logHtml = result.logFile ? `<div class="log-path">Log saved to: ${escapeHtml(result.logFile)}</div>` : '';
    const scriptHtml = result.scriptPath ? `<div class="script-path">Latest script: ${escapeHtml(result.scriptPath)}</div>` : '';
    const reportHtml = result.reportPath ? `<div class="report-path">Updated report: ${escapeHtml(result.reportPath)}</div>` : '';
    const messageHtml = escapeHtml(result.message || (result.success ? 'Completed' : 'Failed'));
    executionLog.innerHTML = `
        <div class="execution-message ${result.success ? 'success' : 'error'}">${messageHtml}</div>
        ${outputHtml}
        ${logHtml}
        ${scriptHtml}
        ${reportHtml}
    `;
}

function setWorkflowStatus(message, type = 'info') {
    if (!workflowStatus) return;
    workflowStatus.textContent = message || '';
    workflowStatus.className = `workflow-status ${type}`;
    workflowStatus.hidden = !message;
}

function updateButtonState() {
    if (submitRequestButton) {
        submitRequestButton.disabled = isSubmitting || isExecuting;
    }
    if (proceedButton) {
        proceedButton.disabled = isSubmitting || isExecuting || !latestSummary;
    }
    if (resetButton) {
        resetButton.disabled = isSubmitting || isExecuting;
    }
    if (requestInput) {
        requestInput.disabled = isSubmitting;
    }
    updateExecuteButtonState();
}

function updateExecuteButtonState() {
    const executeButton = document.getElementById('executeScriptButton');
    if (!executeButton) {
        return;
    }
    const hasScript = !!lastGeneratedScript;
    executeButton.disabled = !hasScript || isSubmitting || isExecuting;
}

function enableExecuteButton() {
    lastGeneratedScript = lastGeneratedScript?.trim() || '';
    updateExecuteButtonState();
}

function disableExecuteButton() {
    lastGeneratedScript = lastGeneratedScript?.trim() || '';
    const executeButton = document.getElementById('executeScriptButton');
    if (executeButton) {
        executeButton.disabled = true;
    }
}

function startScriptPolling() {
    if (scriptPollingHandle !== null) {
        return;
    }
    scriptPollingHandle = window.setInterval(() => {
        refreshGeneratedScriptIfPresent();
    }, SCRIPT_REFRESH_INTERVAL_MS);
}

function stopScriptPolling() {
    if (scriptPollingHandle !== null) {
        window.clearInterval(scriptPollingHandle);
        scriptPollingHandle = null;
    }
}

async function sendStageRequest(stage, message, summary = null) {
    const payload = { message, stage };
    if (summary) {
        payload.summary = summary;
    }

    const response = await fetch('/api/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
    });

    if (!response.ok) {
        throw new Error(`Stage request failed with status ${response.status}`);
    }

    const text = await response.text();
    return text.trim();
}

async function executeGeneratedScript(scriptText) {
    const result = {
        success: false,
        message: '',
        output: '',
        logFile: '',
        reportPath: '',
        scriptPath: ''
    };

    try {
        const response = await fetch('/api/run-script', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                scriptBase64: toBase64(scriptText),
                summaryBase64: latestSummary ? toBase64(latestSummary) : '',
                requestBase64: latestRequest ? toBase64(latestRequest) : ''
            })
        });
        const payload = await response.json();
        result.success = response.ok && payload.status === 'success';
        result.message = payload.message || (result.success ? 'Execution completed.' : 'Execution failed.');
        result.output = payload.output || '';
        result.logFile = payload.logFile || '';
        result.reportPath = payload.reportPath || '';
        result.scriptPath = payload.scriptPath || '';
        if (result.success && result.reportPath && reportFrame) {
            reportFrame.dataset.baseSrc = result.reportPath;
        }
    } catch (error) {
        result.success = false;
        result.message = error.message;
    }

    return result;
}

async function executeGeneratedScriptWithButton(scriptText) {
    const executeButton = document.getElementById('executeScriptButton');
    if (!executeButton) return;
    
    const originalText = executeButton.textContent;
    executeButton.textContent = 'Executing...';
    executeButton.disabled = true;
    
    try {
        const result = await executeGeneratedScript(scriptText);
        if (result.success) {
            setWorkflowStatus('Report updated successfully.', 'success');
            await refreshGeneratedScriptIfPresent();
            reloadReportFrame();
        } else {
            setWorkflowStatus(`Script execution failed: ${result.message}`, 'error');
        }
        renderExecutionLog(result);
    } catch (error) {
        console.error('Script execution failed:', error);
        setWorkflowStatus(`Execution error: ${error.message}`, 'error');
    } finally {
        executeButton.textContent = originalText;
        executeButton.disabled = false;
    }
}

async function refreshGeneratedScriptIfPresent(force = false) {
    if (!force && Date.now() - lastScriptTimestamp < 1000) {
        return;
    }
    try {
        const scriptText = await fetchLatestGeneratedScript();
        if (scriptText) {
            renderScript(scriptText);
        } else {
            disableExecuteButton();
        }
    } catch (error) {
        console.warn('No generated script available yet:', error.message);
        disableExecuteButton();
    }
}

async function fetchLatestGeneratedScript() {
    const response = await fetch('/api/generated-script', { cache: 'no-store' });
    if (!response.ok) {
        throw new Error(`Fetch failed with status ${response.status}`);
    }
    const text = await response.text();
    lastScriptTimestamp = Date.now();
    return text.trim();
}

function initializeReportFrameSizing() {
    if (!reportFrame) return;

    const handleFrameLoad = () => {
        if (reportResizeObserver) {
            reportResizeObserver.disconnect();
            reportResizeObserver = null;
        }

        adjustReportFrameHeight();

        try {
            const frameDoc = reportFrame.contentDocument || reportFrame.contentWindow.document;
            if (!frameDoc) return;

            frameDoc.documentElement.style.background = 'transparent';
            frameDoc.body.style.margin = '0';

            if (typeof ResizeObserver === 'function') {
                reportResizeObserver = new ResizeObserver(() => adjustReportFrameHeight());
                reportResizeObserver.observe(frameDoc.documentElement);
            }
        } catch (error) {
            console.warn('Unable to observe report frame content:', error);
        }
    };

    reportFrame.addEventListener('load', handleFrameLoad);
    window.addEventListener('resize', adjustReportFrameHeight);

    if (reportFrame.contentDocument?.readyState === 'complete') {
        handleFrameLoad();
    }
}

function adjustReportFrameHeight() {
    if (!reportFrame) return;
    try {
        const frameDoc = reportFrame.contentDocument || reportFrame.contentWindow.document;
        if (!frameDoc) return;
        const contentHeight = frameDoc.documentElement.scrollHeight;
        const minHeight = Math.max(window.innerHeight - 160, 400);
        reportFrame.style.height = `${Math.max(contentHeight, minHeight)}px`;
    } catch (error) {
        console.warn('Unable to adjust report frame height:', error);
    }
}

function reloadReportFrame() {
    if (!reportFrame) return;
    const baseSrc = reportFrame.dataset.baseSrc || reportFrameBaseSrc;
    if (!baseSrc) return;
    const separator = baseSrc.includes('?') ? '&' : '?';
    reportFrame.src = `${baseSrc}${separator}ts=${Date.now()}`;
}

function updateConnectionStatus() {
    fetch('/api/chat', { method: 'GET' })
        .then(response => {
            if (response.ok) {
                hideConnectionError();
            } else {
                showConnectionError();
            }
        })
        .catch(() => showConnectionError());
}

function showConnectionError() {
    if (!connectionStatus) return;
    connectionStatus.textContent = 'Connection error - please check if the backend is running';
    connectionStatus.style.display = 'block';
}

function hideConnectionError() {
    if (!connectionStatus) return;
    connectionStatus.style.display = 'none';
}

function openChatWindow() {
    if (isChatOpen) return;
    chatWindow.hidden = false;
    chatWindow.setAttribute('aria-hidden', 'false');
    document.body.classList.add('chat-open');
    chatLauncher.setAttribute('aria-expanded', 'true');
    isChatOpen = true;
    requestInput?.focus();
}

function closeChatWindow() {
    if (!isChatOpen) return;
    chatWindow.hidden = true;
    chatWindow.setAttribute('aria-hidden', 'true');
    document.body.classList.remove('chat-open');
    chatLauncher.setAttribute('aria-expanded', 'false');
    isChatOpen = false;
    chatLauncher.focus();
}

function ensureChatClosed() {
    chatWindow.hidden = true;
    chatWindow.setAttribute('aria-hidden', 'true');
    document.body.classList.remove('chat-open');
    chatLauncher.setAttribute('aria-expanded', 'false');
    isChatOpen = false;
}

function toggleChatWindow() {
    if (isChatOpen) {
        closeChatWindow();
    } else {
        openChatWindow();
    }
}

function beginChatDrag(event) {
    if (!chatWindow) return;
    if (event.target.closest('button')) {
        return;
    }
    const rect = chatWindow.getBoundingClientRect();
    if (!hasManualPosition) {
        chatWindow.style.left = `${rect.left}px`;
        chatWindow.style.top = `${rect.top}px`;
        chatWindow.style.right = 'auto';
        chatWindow.style.bottom = 'auto';
        hasManualPosition = true;
    }
    isDraggingWindow = true;
    dragPointerId = event.pointerId;
    dragOffsetX = event.clientX - rect.left;
    dragOffsetY = event.clientY - rect.top;
    if (chatHeader) {
        try {
            chatHeader.setPointerCapture(dragPointerId);
        } catch (err) {
            // ignore capture errors
        }
        chatHeader.classList.add('dragging');
    }
    event.preventDefault();
}

function handleChatDrag(event) {
    if (!isDraggingWindow || !chatWindow) return;
    if (dragPointerId !== null && event.pointerId !== dragPointerId) {
        return;
    }
    let newLeft = event.clientX - dragOffsetX;
    let newTop = event.clientY - dragOffsetY;
    const maxLeft = window.innerWidth - chatWindow.offsetWidth - 16;
    const maxTop = window.innerHeight - chatWindow.offsetHeight - 16;
    newLeft = Math.min(Math.max(16, newLeft), Math.max(16, maxLeft));
    newTop = Math.min(Math.max(16, newTop), Math.max(16, maxTop));
    chatWindow.style.left = `${newLeft}px`;
    chatWindow.style.top = `${newTop}px`;
}

function endChatDrag(event) {
    if (!isDraggingWindow) return;
    if (dragPointerId !== null && event.pointerId !== dragPointerId) {
        return;
    }
    isDraggingWindow = false;
    if (chatHeader && dragPointerId !== null) {
        try {
            chatHeader.releasePointerCapture(dragPointerId);
        } catch (err) {
            // ignore release errors
        }
        chatHeader.classList.remove('dragging');
    }
    dragPointerId = null;
}

function escapeHtml(value) {
    if (!value) return '';
    return value
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

function autoSizeTextarea() {
    this.style.height = 'auto';
    this.style.height = Math.min(this.scrollHeight, 240) + 'px';
}

function toBase64(value) {
    if (!value) return '';
    return window.btoa(unescape(encodeURIComponent(value)));
}
