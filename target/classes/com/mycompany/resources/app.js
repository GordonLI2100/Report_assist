/* Legacy chat implementation kept for fallback reference.
// DOM Elements
const chatMessages = document.getElementById('chatMessages');
const chatInput = document.getElementById('chatInput');
const sendButton = document.getElementById('sendButton');
const resetButton = document.getElementById('resetButton');
const uploadButton = document.getElementById('uploadButton');
const imageInput = document.getElementById('imageInput');
const attachmentPreview = document.getElementById('attachmentPreview');
const attachmentName = document.getElementById('attachmentName');
const removeAttachment = document.getElementById('removeAttachment');
const chatWindow = document.getElementById('chatWindow');
const chatLauncher = document.getElementById('chatLauncher');
const reportFrame = document.getElementById('reportFrame');
const REFRESH_SENTINEL = '[[refresh-report]]';
const reportFrameBaseSrc = reportFrame ? (reportFrame.dataset.baseSrc || reportFrame.getAttribute('src')) : null;
if (reportFrame && reportFrameBaseSrc) {
    reportFrame.dataset.baseSrc = reportFrameBaseSrc;
}

// State
let isWaitingForResponse = false;
let selectedFile = null;
let isChatOpen = false;
let reportResizeObserver = null;

// Initialize the application
document.addEventListener('DOMContentLoaded', function() {
    // Force light theme by default
    document.body.setAttribute('data-theme', 'light');
    ensureChatClosed();
    initializeEventListeners();
    initializeReportFrameSizing();
    updateConnectionStatus();
});

// Event Listeners
function initializeEventListeners() {
    // Send button click
    sendButton.addEventListener('click', sendMessage);

    // Enter key in textarea
    chatInput.addEventListener('keydown', function(e) {
        if (e.key === 'Enter' && !e.shiftKey) {
            e.preventDefault();
            sendMessage();
        }
    });

    // Reset button
    resetButton.addEventListener('click', resetChat);

    // Upload button
    uploadButton.addEventListener('click', () => {
        imageInput.click();
    });

    // Image input change
    imageInput.addEventListener('change', handleFileSelect);

    // Remove attachment
    removeAttachment.addEventListener('click', removeSelectedFile);

    // Drag and drop
    chatMessages.addEventListener('dragover', function(e) {
        e.preventDefault();
        chatMessages.classList.add('drag-over');
    });

    chatMessages.addEventListener('dragleave', function(e) {
        e.preventDefault();
        chatMessages.classList.remove('drag-over');
    });

    chatMessages.addEventListener('drop', function(e) {
        e.preventDefault();
        chatMessages.classList.remove('drag-over');
        const files = e.dataTransfer.files;
        if (files.length > 0) {
            handleFileSelect({ target: { files } });
        }
    });

    // Chat window controls
    chatLauncher.addEventListener('click', toggleChatWindow);

    document.addEventListener('keydown', (event) => {
        if (event.key === 'Escape' && isChatOpen) {
            closeChatWindow();
        }
    });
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
                reportResizeObserver = new ResizeObserver(() => {
                    adjustReportFrameHeight();
                });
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

// Send message to backend
async function sendMessage() {
    if (isWaitingForResponse) return;

    const message = chatInput.value.trim();
    if (!message && !selectedFile) return;

    // Clear input
    chatInput.value = '';

    // Add user message to chat
    addMessage(message, 'user', selectedFile);

    // Clear attachment after sending
    removeSelectedFile();

    // Show loading indicator
    showLoadingIndicator();

    isWaitingForResponse = true;
    updateSendButtonState();

    try {
        // Prepare request data
        const requestData = {
            message: message
        };

        // Add image data if selected
        if (selectedFile && selectedFile.type.startsWith('image/')) {
            const base64 = await fileToBase64(selectedFile);
            requestData.image = base64;
        }

        // Send request to backend
        const response = await fetch('/api/chat', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            },
            body: JSON.stringify(requestData)
        });

        if (!response.ok) {
            throw new Error(`HTTP error! status: ${response.status}`);
        }

        // Remove loading indicator
        hideLoadingIndicator();

        // Handle streaming response
        await handleStreamingResponse(response);

    } catch (error) {
        console.error('Error sending message:', error);
        hideLoadingIndicator();
        addMessage(`Error: ${error.message}`, 'bot');
        showConnectionError();
    } finally {
        isWaitingForResponse = false;
        updateSendButtonState();
    }
}

// Handle streaming response from backend
async function handleStreamingResponse(response) {
    const reader = response.body.getReader();
    const decoder = new TextDecoder();

    let accumulatedText = '';
    let refreshTriggered = false;
    const botMessageDiv = addMessage('', 'bot');

    try {
        while (true) {
            const { done, value } = await reader.read();
            if (done) break;

            const chunk = decoder.decode(value, { stream: true });
            accumulatedText += chunk;

            if (!refreshTriggered && accumulatedText.includes(REFRESH_SENTINEL)) {
                refreshTriggered = true;
                reloadReportFrame();
            }

            // Update the message content
            const messageContent = botMessageDiv.querySelector('.message.bot');
            if (messageContent) {
                messageContent.innerHTML = marked.parse(stripRefreshDirective(accumulatedText));
            }
        }
    } catch (error) {
        console.error('Error reading stream:', error);
        const message = `${stripRefreshDirective(accumulatedText)}\n\nError: ${error.message}`;
        botMessageDiv.querySelector('.message.bot').innerHTML = marked.parse(message);
    }
}

// Add message to chat
function addMessage(content, sender, file = null) {
    const template = document.getElementById(sender === 'user' ? 'userMessageTemplate' : 'botMessageTemplate');
    const fragment = template.content.cloneNode(true);
    const messageWrapper = fragment.firstElementChild;
    const messageDiv = messageWrapper.querySelector('.message');

    if (file && sender === 'user') {
        // Add file attachment to user message
        const attachmentDiv = document.createElement('div');
        attachmentDiv.className = 'attachment-preview';
        attachmentDiv.innerHTML = `
            <span class="attachment-name">${file.name}</span>
            <button type="button" class="attachment-remove" aria-label="Remove attachment">&times;</button>
        `;
        messageDiv.appendChild(attachmentDiv);
    }

    if (content) {
        messageDiv.innerHTML = marked.parse(content);
    }

    chatMessages.appendChild(messageWrapper);
    scrollToBottom();
    return messageWrapper;
}

// Show loading indicator
function showLoadingIndicator() {
    const template = document.getElementById('typingIndicatorTemplate');
    const indicator = template.content.cloneNode(true);
    chatMessages.appendChild(indicator);
    scrollToBottom();
}

// Hide loading indicator
function hideLoadingIndicator() {
    const indicator = document.getElementById('loading-indicator');
    if (indicator) {
        indicator.remove();
    }
}

// Reset chat
async function resetChat() {
    if (isWaitingForResponse) return;

    try {
        const response = await fetch('/api/reset', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            }
        });

        if (response.ok) {
            // Clear existing messages from the panel
            chatMessages.innerHTML = '';

            hideConnectionError();
        } else {
            throw new Error(`Reset failed: ${response.status}`);
        }
    } catch (error) {
        console.error('Error resetting chat:', error);
        addMessage(`Error resetting chat: ${error.message}`, 'bot');
        showConnectionError();
    }
}

// Handle file selection
function handleFileSelect(event) {
    const files = event.target.files;
    if (files.length > 0) {
        selectedFile = files[0];
        attachmentName.textContent = selectedFile.name;
        attachmentPreview.hidden = false;
        chatInput.focus();
    }
}

// Remove selected file
function removeSelectedFile() {
    selectedFile = null;
    attachmentPreview.hidden = true;
    imageInput.value = '';
}

// File to base64 conversion
function fileToBase64(file) {
    return new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.readAsDataURL(file);
        reader.onload = () => resolve(reader.result);
        reader.onerror = error => reject(error);
    });
}

// Update send button state
function updateSendButtonState() {
    sendButton.disabled = isWaitingForResponse;
    chatInput.disabled = isWaitingForResponse;
}

function openChatWindow() {
    if (isChatOpen) return;

    chatWindow.hidden = false;
    chatWindow.setAttribute('aria-hidden', 'false');
    document.body.classList.add('chat-open');
    chatLauncher.setAttribute('aria-expanded', 'true');
    isChatOpen = true;
    chatInput.focus();
    scrollToBottom();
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

function adjustReportFrameHeight() {
    if (!reportFrame) return;

    try {
        const frameDoc = reportFrame.contentDocument || reportFrame.contentWindow.document;
        if (!frameDoc) return;

        const contentHeight = frameDoc.documentElement.scrollHeight;
        const minHeight = Math.max(window.innerHeight - 160, 400);
        const desiredHeight = Math.max(contentHeight, minHeight);
        reportFrame.style.height = `${desiredHeight}px`;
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

// Update connection status
function updateConnectionStatus() {
    fetch('/api/chat', {
        method: 'GET',
    }).then(response => {
        if (response.ok) {
            hideConnectionError();
        } else {
            showConnectionError();
        }
    }).catch(() => {
        showConnectionError();
    });
}

// Show connection error
function showConnectionError() {
    const statusDiv = document.getElementById('connection-status');
    statusDiv.textContent = 'Connection error - please check if the backend is running';
    statusDiv.style.display = 'block';
}

// Hide connection error
function hideConnectionError() {
    const statusDiv = document.getElementById('connection-status');
    statusDiv.style.display = 'none';
}

function stripRefreshDirective(text) {
    if (!text) return '';
    return text.split(REFRESH_SENTINEL).join('');
}

// Scroll to bottom of chat
function scrollToBottom() {
    chatMessages.scrollTop = chatMessages.scrollHeight;
}

// Auto-resize textarea
chatInput.addEventListener('input', function() {
    this.style.height = 'auto';
    this.style.height = Math.min(this.scrollHeight, 200) + 'px';
});

*/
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

document.addEventListener('DOMContentLoaded', () => {
    document.body.setAttribute('data-theme', 'light');
    ensureChatClosed();
    initializeWorkflowEventListeners();
    initializeReportFrameSizing();
    updateConnectionStatus();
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
            // Show the execute button
            const executeButton = document.createElement('button');
            executeButton.id = 'executeScriptButton';
            executeButton.className = 'primary-button';
            executeButton.textContent = 'Execute R Script';
            executeButton.style.marginTop = '10px';
            executeButton.disabled = isExecuting;
            
            const executionSection = document.getElementById('executionSection');
            const scriptOutput = document.getElementById('scriptOutput');
            
            // Remove any existing execute button
            const existingButton = document.getElementById('executeScriptButton');
            if (existingButton) {
                existingButton.remove();
            }
            
            executionSection.querySelector('.execution-header').after(executeButton);
            
            executeButton.addEventListener('click', function() {
                executeGeneratedScriptWithButton(scriptText);
            });
            
            executionSection.hidden = false;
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
    scriptOutputElement.textContent = scriptText || '# No script returned';
    scriptOutputElement.className = 'language-r';
    
    // Ensure the execution section is visible
    const executionSection = document.getElementById('executionSection');
    if (executionSection) {
        executionSection.hidden = false;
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
    // Update the execute script button if it exists
    const executeButton = document.getElementById('executeScriptButton');
    if (executeButton) {
        executeButton.disabled = isSubmitting || isExecuting;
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
