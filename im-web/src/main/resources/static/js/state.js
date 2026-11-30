// ===== 全局状态（集中声明，供其他模块共享） =====
let token = null;
let userId = null;
let ws = null;
let pendingPackets = [];
let users = [];
let groups = [];
let conversationByKey = {};
let unreadByKey = {};
let currentConversation = null;
let currentGroupId = null;
let lastSeqMap = {};
let messagesMap = {};
let suggestionsMap = {};
let usedSuggestions = new Set();
let readStatusMap = {};
let typingUsers = {};
let seenMessageKeys = {};
let pendingMentionIds = new Set();
let pendingMentionAll = false;
let mentionQueryStart = -1;
let mentionRequestId = 0;
let mentionActiveIndex = 0;
let mentionMembersCache = {};
let collapsedDepartments = new Set();
let departmentKeys = [];
let selectedCreateGroupUserIds = new Set();
let groupCandidateUsers = [];

// ===== 客服嵌入模式（外部客户弹窗） =====
let embedMode = false;
let currentRole = null;
let embedRoles = null;

// ===== 常量 =====
const WS_PORT = 8081;
const WS_PROTOCOL = location.protocol === 'https:' ? 'wss:' : 'ws:';