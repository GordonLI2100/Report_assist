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

// State
let isWaitingForResponse = false;
let selectedFile = null;

// Initialize the application
document.addEventListener('DOMContentLoaded', function() {
    initializeEventListeners();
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
            // Prevent caches/proxies from buffering
            cache: 'no-store',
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
    const botWrapperEl = addMessage('', 'bot');
    // Fallback for browsers/environments without streaming support
    if (!response.body || typeof response.body.getReader !== 'function') {
        try {
            const text = await response.text();
            const messageContent = botWrapperEl.querySelector('.message.bot');
            if (messageContent) {
                messageContent.innerHTML = marked.parse(text);
            }
        } catch (error) {
            console.error('Error reading response text:', error);
            const messageContent = botWrapperEl.querySelector('.message.bot');
            if (messageContent) {
                messageContent.innerHTML = marked.parse(`Error: ${error.message}`);
            }
        }
        return;
    }

    const reader = response.body.getReader();
    const decoder = new TextDecoder('utf-8', { fatal: false });
    let accumulatedText = '';

    try {
        while (true) {
            const { done, value } = await reader.read();
            if (done) break;

            const chunk = decoder.decode(value, { stream: true });
            accumulatedText += chunk;

            const messageContent = botWrapperEl.querySelector('.message.bot');
            if (messageContent) {
                messageContent.innerHTML = marked.parse(accumulatedText);
            }
            // Yield to the event loop to paint updates
            await new Promise(r => setTimeout(r, 0));
        }
    } catch (error) {
        console.error('Error reading stream:', error);
        const messageContent = botWrapperEl.querySelector('.message.bot');
        if (messageContent) {
            messageContent.innerHTML = marked.parse(accumulatedText + `\n\nError: ${error.message}`);
        }
    }
}

// Add message to chat
function addMessage(content, sender, file = null) {
    const template = document.getElementById(sender === 'user' ? 'userMessageTemplate' : 'botMessageTemplate');
    const fragment = template.content.cloneNode(true);
    const wrapperEl = fragment.querySelector('.message-wrapper');
    const messageDiv = fragment.querySelector('.message');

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

    chatMessages.appendChild(fragment);
    scrollToBottom();
    return wrapperEl;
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
            // Clear all messages except the initial bot message
            const initialMessage = chatMessages.querySelector('.message-wrapper');
            chatMessages.innerHTML = '';
            if (initialMessage) {
                chatMessages.appendChild(initialMessage);
            }

            // Add a confirmation message
            addMessage('Chat has been reset. How can I help you?', 'bot');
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

// Scroll to bottom of chat
function scrollToBottom() {
    chatMessages.scrollTop = chatMessages.scrollHeight;
}

// Auto-resize textarea
chatInput.addEventListener('input', function() {
    this.style.height = 'auto';
    this.style.height = Math.min(this.scrollHeight, 200) + 'px';
});
