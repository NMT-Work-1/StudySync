"use strict";

// ======================================================
// STUDYSYNC - EXECUTIVE WORKSPACE

// Frontend: HTML, CSS, Vanilla JavaScript
// Backend: Java Servlet, Apache Tomcat, PostgreSQL
// ======================================================


// ======================================================
// 1. DOM HELPERS
// ======================================================

const $ = selector => document.querySelector(selector);

const $$ = selector => document.querySelectorAll(selector);

function on(selector, event, handler) {
    $$(selector).forEach(element => {
        element.addEventListener(event, handler);
    });
}

function setText(selector, value) {
    const element = $(selector);

    if (element) {
        element.textContent = value;
    }
}

function setHTML(selector, value) {
    const element = $(selector);

    if (element) {
        element.innerHTML = value;
    }
}

function setHidden(selector, hidden) {
    const element = $(selector);

    if (element) {
        element.hidden = hidden;
    }
}

function escapeHTML(value) {
    return String(value ?? "").replace(/[&<>"']/g, char => ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;"
    })[char]);
}

const esc = escapeHTML;

function uid() {
    return globalThis.crypto?.randomUUID?.()
        || `${Date.now()}-${Math.random()}`;
}

function empty(message) {
    return `<p class="empty-state">${esc(message)}</p>`;
}


// ======================================================
// 2. DATE AND TIME HELPERS
// ======================================================

function toISO(date) {
    const d = new Date(date);

    const year = d.getFullYear();

    const month = String(
        d.getMonth() + 1
    ).padStart(2, "0");

    const day = String(
        d.getDate()
    ).padStart(2, "0");

    return `${year}-${month}-${day}`;
}

function dayOffset(days) {
    const date = new Date();

    date.setDate(
        date.getDate() + days
    );

    return toISO(date);
}

function validTime(value) {
    return typeof value === "string"
        && /^([01]\d|2[0-3]):[0-5]\d$/.test(value);
}

function timeToMinutes(time) {
    const [hours, minutes] =
        String(time).split(":").map(Number);

    return hours * 60 + minutes;
}

function minutesToTime(minutes) {
    const hours = String(
        Math.floor(minutes / 60)
    ).padStart(2, "0");

    const mins = String(
        minutes % 60
    ).padStart(2, "0");

    return `${hours}:${mins}`;
}

function displayTime(time) {
    if (!time) return "";

    const [hours, minutes] =
        String(time).split(":").map(Number);

    if (
        !Number.isFinite(hours)
        || !Number.isFinite(minutes)
        || hours < 0
        || hours > 23
        || minutes < 0
        || minutes > 59
    ) {
        return String(time);
    }

    const suffix = hours >= 12
        ? "PM"
        : "AM";

    return `${hours % 12 || 12}:`
        + `${String(minutes).padStart(2, "0")} `
        + suffix;
}

function eventTime(event) {
    const start = displayTime(event.start);
    const end = displayTime(event.end);

    return start && end
        ? `${start} – ${end}`
        : start || end || "Time not specified";
}

function eventTitle(event) {
    return String(event.title || "").replace(/^Due:\s*/i, "");
}

function isCompleted(item) {
    if (!item) return false;

    const status = String(
        item.status || ""
    ).toLowerCase();

    return item.done === true
        || item.completed === true
        || status === "completed"
        || status === "done";
}

function validDate(value) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
        return false;
    }

    const date = new Date(`${value}T12:00:00`);

    return !Number.isNaN(date.getTime())
        && toISO(date) === value;
}


// ======================================================
// 3. API CONFIGURATION
// ======================================================

const API = {
    tasks: "api/tasks",

    session: "api/session",
    login: "api/login",
    register: "api/register",
    logout: "api/logout",

    forgotPassword: "api/auth/forgot-password",
    resetPassword: "api/auth/reset-password",

    events: "api/calendar",
    notes: "api/notes",

    chat: "api/agent",
    approval: "api/agent/approvals",

    settings: "api/settings"
};


// Enable unconfirmed backend features only after
// the backend team confirms their implementation.

const CONFIG = {

    // Existing task GET and POST are retained.

    taskMutations: true,

    microtaskAPI: true,

    calendarAPI: true,

    notesAPI: true,

    agentAPI: true,

    settingsAPI: true,

    requireSession: true,

    pollInterval: 10000,

    passwordMinimum: 15
};


// Explicit browser-only demo mode.

const DEMO = new URLSearchParams(
    window.location.search
).get("demo") === "1";

const TASK_API = API.tasks;

const STORAGE_KEY = "studysync-demo-v1";

const DEMO_STORAGE_KEY = "studysync-demo-v3";

const THEME_KEY = "studysync-theme";


// ======================================================
// 4. APPLICATION STATE
// ======================================================

function createInitialState() {
    return {
        tasks: [],
        events: [],
        notes: [],
        messages: [],

        settings: {
            start: "09:00",
            end: "21:00"
        }
    };
}

let state = createInitialState();

let user = null;

let generation = 0;

let tasksLoaded = false;
let tasksBusy = false;

let busyRequests = 0;

let currentView = "Dashboard";

let editingTask = null;

let selectedDate = dayOffset(0);

let calendarMonth = new Date();

let filteredTasks = null;

let calendarEvents = null;

let calendarRequest = 0;

let taskFilterRequest = 0;

let selectedNote = null;

let currentNoteTags = [];

let currentNoteCategory = "Other";

let currentNoteFavorite = false;

let noteDirty = false;

let noteRevision = 0;

let noteTimer = null;

let noteQueue = Promise.resolve();

let registering = false;

let authView = "login";

let agentBusy = false;

let agentPolling = false;

let approvalBusy = new Set();

let toastTimeout = null;

let resetToken = new URLSearchParams(
    window.location.search
).get("token");


// Remove reset token from visible URL.

if (resetToken) {
    const url = new URL(window.location.href);

    url.searchParams.delete("token");

    history.replaceState(
        null,
        "",
        url.toString()
    );
}


// ======================================================
// 5. LOCAL STORAGE HELPERS
// ======================================================

function readStorage(key) {
    try {
        return localStorage.getItem(key);

    } catch (error) {
        console.warn(
            "Storage unavailable:",
            error
        );

        return null;
    }
}

function writeStorage(key, value) {
    try {
        localStorage.setItem(key, value);

        return true;

    } catch (error) {
        console.warn(
            "Storage unavailable:",
            error
        );

        return false;
    }
}

function parseStorage(key) {
    try {
        return JSON.parse(
            readStorage(key)
        ) || {};

    } catch {
        return {};
    }
}


// Migrate previously saved string notes.

function normalizeNote(note) {

    if (typeof note === "string") {
        return {
            id: uid(),

            title:
                note.slice(0, 60)
                || "Untitled note",

            body: note,

            category: "Other",

            tags: [],

            favorite: false,

            updatedAt: new Date().toISOString()
        };
    }

    return {
        ...note,

        id: note.id ?? uid(),

        title: String(
            note.title || "Untitled note"
        ),

        body: String(
            note.body ?? note.content ?? ""
        ),

        category: note.category || "Other",

        tags: Array.isArray(note.tags)
            ? note.tags.map(String)
            : [],

        favorite: note.favorite === true,

        updatedAt: note.updatedAt || ""
    };
}


// Browser-only storage is restricted to demo mode.
// Production data must be obtained from the server.

function saveState() {
    if (!DEMO) {
        return false;
    }

    return writeStorage(
        DEMO_STORAGE_KEY,
        JSON.stringify(state)
    );
}

function loadDemoState() {

    const oldState =
        parseStorage(STORAGE_KEY);

    const saved =
        parseStorage(DEMO_STORAGE_KEY);

    state = createInitialState();

    state.tasks = Array.isArray(saved.tasks)
        ? saved.tasks.map(normalizeTask)
        : [];

    state.notes = (
        Array.isArray(saved.notes)

            ? saved.notes

            : Array.isArray(oldState.notes)

                ? oldState.notes

                : []
    )
        .filter(note =>
            note && (
                typeof note === "string"
                || typeof note === "object"
            )
        )
        .map(normalizeNote);

    state.messages =
        Array.isArray(saved.messages)
            ? saved.messages
            : [];

    state.events = Array.isArray(saved.events)

        ? saved.events

        : [
            {
                id: "sample-class",

                title: "Computer Networks Lecture",

                date: dayOffset(0),

                start: "10:00",

                end: "11:15",

                type: "Class"
            },

            {
                id: "sample-work",

                title: "Part-time Work Shift",

                date: dayOffset(0),

                start: "16:00",

                end: "20:00",

                type: "Work"
            }
        ];

    const settings =
        saved.settings || oldState.settings;

    if (
        settings
        && validTime(settings.start)
        && validTime(settings.end)
        && settings.start < settings.end
    ) {
        state.settings = settings;
    }

    tasksLoaded = true;

    planSchedule();

    saveState();
}


// ======================================================
// 6. UI FEEDBACK
// ======================================================

function showToast(message, error = false) {
    const toast = $("#toast");

    if (!toast) {
        console.info(message);
        return;
    }

    clearTimeout(toastTimeout);

    toast.textContent = message;

    toast.classList.toggle("error", error);

    toast.classList.add("show");

    toastTimeout = setTimeout(() => {
        toast.classList.remove("show");
    }, 3500);
}

function fail(error) {
    console.error(error);

    showToast(
        error?.message || "Request failed.",
        true
    );
}

function setLoading(loading) {

    if (loading) {
        busyRequests++;

    } else {
        busyRequests = Math.max(
            0,
            busyRequests - 1
        );
    }

    setHidden(
        "#busy",
        busyRequests === 0
    );
}

function requireFeature(enabled, feature) {
    if (!enabled && !DEMO) {
        throw new Error(
            `${feature} backend is not enabled.`
        );
    }
}

function lockForm(form, callback) {

    return async event => {

        event.preventDefault();

        if (form.dataset.busy === "true") {
            return;
        }

        form.dataset.busy = "true";

        const buttons = [
            ...form.querySelectorAll("button")
        ];

        const previous = buttons.map(
            button => button.disabled
        );

        buttons.forEach(button => {
            button.disabled = true;
        });

        try {
            await callback(event);

        } catch (error) {
            fail(error);

        } finally {

            delete form.dataset.busy;

            buttons.forEach((button, index) => {
                button.disabled = previous[index];
            });
        }
    };
}


// ======================================================
// 7. GENERAL REST API REQUEST
// ======================================================

let csrfToken = null;

async function ensureCsrfToken() {

    const response = await fetch(
        "api/csrf-token",
        {
            method: "GET",
            credentials: "same-origin",
            cache: "no-store",
            headers: {
                Accept: "application/json"
            }
        }
    );

    let token = response.headers.get("X-CSRF-Token");

    if (!token) {
        try {
            const data = await response.json();
            token = data?.token || null;
        } catch {
            token = null;
        }
    }

    if (!response.ok || !token) {
        throw new Error("Unable to retrieve CSRF token.");
    }

    csrfToken = token;

    return csrfToken;
}

async function requestAPI(
    url,
    method = "GET",
    body
) {

    const epoch = generation;
    const upperMethod = method.toUpperCase();
    const isModifying = !["GET", "HEAD", "OPTIONS"].includes(upperMethod);

    setLoading(true);

    try {

        const options = {
            method: upperMethod,

            credentials: "same-origin",

            cache: "no-store",

            headers: {
                Accept: "application/json"
            }
        };

        if (body !== undefined) {

            options.headers["Content-Type"] =
                "application/json";

            options.body = JSON.stringify(body);
        }

        // Ensure a valid CSRF token is attached to modifying requests
        if (isModifying) {

            if (!csrfToken) {
                await ensureCsrfToken();
            }

            options.headers["X-CSRF-Token"] = csrfToken;
        }

        let response = await fetch(
            url,
            options
        );

        // Save CSRF token returned by the server
        const newToken = response.headers.get("X-CSRF-Token");

        if (newToken) {
            csrfToken = newToken;
        }

        // Refresh CSRF token once and retry if a modifying request returned 403
        if (isModifying && response.status === 403) {

            if (epoch !== generation) {
                throw new Error("Session changed.");
            }

            await ensureCsrfToken();

            options.headers["X-CSRF-Token"] = csrfToken;

            response = await fetch(
                url,
                options
            );

            const retryToken = response.headers.get("X-CSRF-Token");

            if (retryToken) {
                csrfToken = retryToken;
            }
        }

        if (epoch !== generation) {
            throw new Error("Session changed.");
        }

        if (response.status === 401) {

            if (user) {
                signOutUI();
            }

            const error = new Error(
                "Please sign in."
            );

            error.status = 401;

            throw error;
        }

        if (response.status === 204) {
            return { success: true };
        }

        let result;

        try {
            result = await response.json();

        } catch {

            const error = new Error(
                `Invalid API response (HTTP ${response.status})`
            );

            error.status = response.status;

            throw error;
        }

        if (epoch !== generation) {
            throw new Error("Session changed.");
        }

        if (
            !response.ok
            || result?.success === false
        ) {

            const error = new Error(
                result?.error
                || result?.message
                || `HTTP ${response.status}`
            );

            error.status = response.status;

            throw error;
        }

        return result?.data ?? result;

    } finally {
        setLoading(false);
    }
}

function extractArray(result, key) {

    const list = Array.isArray(result)

        ? result

        : result?.[key];

    if (!Array.isArray(list)) {
        throw new Error(
            `Invalid ${key} response.`
        );
    }

    return list;
}


// ======================================================
// 8. TASK NORMALIZATION
// ======================================================

function normalizeMicrotask(item) {
    return {
        ...item,

        id: item.id ?? item.microtaskId,

        title: String(
            item.title
            ?? item.name
            ?? "Microtask"
        ),

        done: isCompleted(item),

        date:
            item.date
            ?? item.scheduledDate
            ?? ""
    };
}

function normalizeTask(task) {

    const due = String(
        task.due ?? task.dueDate ?? ""
    ).slice(0, 10);

    const hours = task.durationEstimate != null
        ? Number(task.durationEstimate) / 60
        : Number(task.hours ?? task.estimatedHours ?? 1);

    const microtasks =
        task.microtasks
        ?? task.microTasks
        ?? [];

    return {
        ...task,

        id: task.id ?? task.taskId,

        title: String(
            task.title
            ?? task.name
            ?? "Untitled task"
        ),

        due: validDate(due)
            ? due
            : "",

        hours:
            Number.isFinite(hours)
            && hours > 0
                ? hours
                : 1,

        priority: ["High", "Medium", "Low"]
            .includes(task.priority)

                ? task.priority

                : "Medium",

        done: isCompleted(task),

        microtasks: Array.isArray(microtasks)

            ? microtasks
                .filter(Boolean)
                .map(normalizeMicrotask)

            : []
    };
}


// ======================================================
// 9. TASK DATABASE OPERATIONS
// ======================================================

async function loadTasksFromDatabase() {

    const result = await requestAPI(
        TASK_API
    );

    const rawTasks = extractArray(
        result,
        "tasks"
    ).filter(task =>
        task
        && (task.id ?? task.taskId) != null
    );

    const byId = new Map();

    const copies = rawTasks.map(task => {
        const existingMicrotasks =
            task.microtasks ?? task.microTasks;

        const copy = {
            ...task,
            microtasks: Array.isArray(existingMicrotasks)
                ? [...existingMicrotasks]
                : []
        };

        byId.set(
            String(task.id ?? task.taskId),
            copy
        );

        return copy;
    });

    const topLevelTasks = [];

    for (const task of copies) {
        const taskKey = String(task.id ?? task.taskId);
        const parentId = task.parentTaskId ?? task.parent_task_id;
        const parentKey = parentId != null ? String(parentId) : null;

        if (
            parentKey != null
            && parentKey !== taskKey
            && byId.has(parentKey)
        ) {
            byId.get(parentKey).microtasks.push({
                ...task,
                id: task.id ?? task.taskId ?? task.microtaskId
            });
        } else {
            topLevelTasks.push(task);
        }
    }

    state.tasks = topLevelTasks.map(normalizeTask);

    tasksLoaded = true;

    renderDashboard();
}
function createTaskInDatabase(task) {

    return requestAPI(
        TASK_API,
        "POST",

        {
            title: task.title,

            due: task.due,

            hours: task.hours,

            priority: task.priority
        }
    );
}
function updateTaskInDatabase(id, changes) {

    return requestAPI(
        `${TASK_API}/${encodeURIComponent(id)}`,
        "PATCH",
        changes
    );
}

function deleteTaskFromDatabase(id) {

    return requestAPI(
        `${TASK_API}/${encodeURIComponent(id)}`,
        "DELETE"
    );
}

async function refreshAfterWrite() {

    try {
        await loadTasksFromDatabase();

        return true;

    } catch (error) {

        console.error(
            "Task refresh failed:",
            error
        );

        return false;
    }
}


// ======================================================
// 10. AUTHENTICATION API
// ======================================================

function checkSession() {
    return requestAPI(
        API.session
    );
}

function loginUser(data) {
    return requestAPI(
        API.login,
        "POST",
        data
    );
}

function registerUser(data) {
    return requestAPI(
        API.register,
        "POST",
        data
    );
}

function forgotPassword(data) {
    return requestAPI(
        API.forgotPassword,
        "POST",
        data
    );
}

function resetPassword(data) {
    return requestAPI(
        API.resetPassword,
        "POST",
        data
    );
}

function logoutUser() {
    return requestAPI(
        API.logout,
        "POST"
    );
}


// ======================================================
// 11. AUTHENTICATION PAGE SWITCHING
// ======================================================

function showAuthView(view) {

    authView = view;

    const credentials =
        view === "login"
        || view === "register";

    setHidden(
        "#authCredentials",
        !credentials
    );

    setHidden(
        "#resetRequestView",
        view !== "forgot"
    );

    setHidden(
        "#newPasswordView",
        view !== "reset"
    );

    setText("#authError", "");
    setText("#resetRequestError", "");
    setText("#newPasswordError", "");

    if (credentials) {
        authMode(view === "register");
    }
}

function authMode(value) {

    registering = value;

    const form = $("#authForm");

    if (!form) return;

    setText(
        "#authTitle",
        value
            ? "Create your account"
            : "Welcome back"
    );

    setText(
        "#authSubtitle",
        value

            ? "Start planning, studying, and making progress with StudySync."

            : "Sign in to continue to your academic workspace."
    );

    setHidden("#emailLabel", !value);

    setHidden("#confirmLabel", !value);

    setHidden("#passwordHint", !value);

    setHidden("#loginOptions", value);

    setText(
        "#passwordHint",
        `Use at least ${CONFIG.passwordMinimum} characters.`
    );

    form.elements.email.required = value;

    form.elements.email.disabled = !value;

    form.elements.confirm.required = value;

    form.elements.confirm.disabled = !value;

    form.elements.password.autocomplete =
        value
            ? "new-password"
            : "current-password";

    if (value) {

        form.elements.password.minLength =
            CONFIG.passwordMinimum;

        form.elements.confirm.minLength =
            CONFIG.passwordMinimum;

    } else {

        form.elements.password.removeAttribute(
            "minlength"
        );

        form.elements.confirm.removeAttribute(
            "minlength"
        );
    }

    $("#usernameLabel").firstChild.textContent =
        value
            ? "Username "
            : "Username or email ";

    form.elements.username.placeholder =
        value
            ? "Enter a username"
            : "Enter your username or email";

    setText(
        "#authSubmit",
        value
            ? "▶ Create account"
            : "▶ Log in"
    );

    setText(
        "#authSwitchText",
        value
            ? "Already have an account?"
            : "New to StudySync?"
    );

    setText(
        "#authSwitch",
        value
            ? "Log in"
            : "Create an account"
    );
}

function hideAllPasswords() {

    $$("[data-password]").forEach(button => {

        const input =
            document.getElementById(
                button.dataset.password
            );

        if (!input) return;

        input.type = "password";

        button.textContent = "Show";

        button.setAttribute(
            "aria-label",
            "Show password"
        );
    });
}

function bindPasswordVisibility() {

    on(
        "[data-password]",
        "click",

        event => {

            const button = event.currentTarget;

            const input =
                document.getElementById(
                    button.dataset.password
                );

            if (!input) return;

            const visible =
                input.type === "password";

            input.type = visible
                ? "text"
                : "password";

            button.textContent = visible
                ? "Hide"
                : "Show";

            button.setAttribute(
                "aria-label",
                visible
                    ? "Hide password"
                    : "Show password"
            );
        }
    );
}


// ======================================================
// 12. SESSION MANAGEMENT
// ======================================================

function enter(sessionUser) {

    generation++;

    user = sessionUser || {
        username: "Student"
    };

    setHidden(".shell", false);

    setHidden("#auth", true);

    const name =
        user.username
        || user.email
        || "Student";

    setText(
        ".avatar",
        name.slice(0, 2).toUpperCase()
    );

    setText("#profileName", name);

    setText(
        "#agentConnectionStatus",

        DEMO

            ? "● Demo Copilot"

            : CONFIG.agentAPI

                ? "● Agent workspace"

                : "Agent backend unavailable"
    );

    navigate("Dashboard");
}

function signOutUI() {

    generation++;

    user = null;

    clearTimeout(noteTimer);

    stopTimer();

    duration = 25 * 60;
    remaining = duration;

    setText("#timerMode", "DEEP WORK");

    updateTimer();

    state = createInitialState();

    tasksLoaded = false;
    tasksBusy = false;

    selectedNote = null;

    editingTask = null;

    filteredTasks = null;

    calendarEvents = null;

    calendarRequest++;

    taskFilterRequest++;

    noteRevision++;

    noteDirty = false;

    currentNoteTags = [];

    currentNoteCategory = "Other";

    currentNoteFavorite = false;

    approvalBusy.clear();

    selectedDate = dayOffset(0);

    calendarMonth = new Date();

    resetToken = null;

    [
        "#authForm",
        "#resetRequestForm",
        "#newPasswordForm",
        "#noteEditor",
        "#taskForm",
        "#taskFilter",
        "#agentForm",
        "#fullAgentForm"
    ].forEach(selector => {
        $(selector)?.reset();
    });

    [
        "#brainInput",
        "#noteSearch",
        "#noteCategoryFilter",
        "#eventFilter",
        "#eventStatus"
    ].forEach(selector => {
        const input = $(selector);

        if (input) {
            input.value = "";
        }
    });

    // Clear data rendered for the previous account.

    [
        "#priorityList",
        "#allTasks",
        "#scheduleList",
        "#calendar",
        "#eventDetail",
        "#noteList",
        "#allNotes",
        "#chat",
        "#fullChat",
        "#actionQueue",
        "#recentResults",
        "#noteTags",
        "#detectedCategories",
        "#extractedItems"
    ].forEach(selector => {
        setHTML(selector, "");
    });

    $$("dialog[open]").forEach(dialog => {
        dialog.close();
    });

    setHidden("#profileDropdown", true);

    $("#profileButton")?.setAttribute(
        "aria-expanded",
        "false"
    );

    setText(".avatar", "SS");

    setText("#profileName", "Student");

    setHidden(".shell", true);

    setHidden("#auth", false);

    setText("#authStatus", "");

    hideAllPasswords();

    showAuthView("login");
}


// ======================================================
// 13. LOGIN AND REGISTRATION
// ======================================================

function bindAuthentication() {

    bindPasswordVisibility();

    on("#authSwitch", "click", () => {

        $("#authForm").reset();

        hideAllPasswords();

        setText("#authStatus", "");

        showAuthView(
            registering ? "login" : "register"
        );
    });

    const authForm = $("#authForm");

    if (authForm) {

        authForm.onsubmit = lockForm(

            authForm,

            async () => {

                setText("#authError", "");

                setText("#authStatus", "");

                const data = new FormData(
                    authForm
                );

                const username = String(
                    data.get("username") || ""
                ).trim();

                const email = String(
                    data.get("email") || ""
                ).trim();

                const password = String(
                    data.get("password") || ""
                );

                const confirmPassword = String(
                    data.get("confirm") || ""
                );

                try {

                    if (!username || !password) {

                        throw new Error(
                            "Username and password are required."
                        );
                    }

                    // Registration

                    if (registering) {

                        if (!email) {

                            throw new Error(
                                "Enter your email."
                            );
                        }

                        if (
                            password.length
                            < CONFIG.passwordMinimum
                        ) {

                            throw new Error(
                                `Use at least ${CONFIG.passwordMinimum} characters.`
                            );
                        }

                        if (
                            password !== confirmPassword
                        ) {

                            throw new Error(
                                "Passwords do not match."
                            );
                        }

                        if (!DEMO) {

                            await registerUser({
                                username,
                                email,
                                password
                            });
                        }

                        authForm.reset();

                        hideAllPasswords();

                        showAuthView("login");

                        setText(
                            "#authStatus",

                            DEMO

                                ? "Demo registration completed. No real account was created."

                                : "Account created. Please log in."
                        );

                        return;
                    }

                    // Explicit demo login

                    if (DEMO) {

                        loadDemoState();

                        enter({
                            username: "Demo Student"
                        });

                        authForm.reset();

                        hideAllPasswords();

                        renderAll();

                        return;
                    }

                    // Real login

                    await loginUser({

                        username,

                        password,

                        rememberMe:
                            data.get("remember") === "on"
                    });

                    const session =
                        await checkSession();

                    if (
                        session.authenticated !== true
                        && !(
                            session.user
                            && session.authenticated !== false
                        )
                    ) {

                        throw new Error(
                            "Login session was not established."
                        );
                    }

                    enter(
                        session.user || {
                            username
                        }
                    );

                    authForm.reset();

                    hideAllPasswords();

                    await refreshWorkspace();

                } catch (error) {

                    setText(
                        "#authError",
                        error.message
                    );
                }
            }
        );
    }

    bindPasswordReset();

    on("#logout", "click", async () => {

        const button = $("#logout");

        button.disabled = true;

        try {

            if (noteDirty) {

                const discard = confirm(
                    "You have unsaved note changes. Sign out anyway?"
                );

                if (!discard) return;
            }

            if (!DEMO) {
                await logoutUser();
            }

            signOutUI();

            showToast("Signed out.");

        } catch (error) {
            fail(error);

        } finally {
            button.disabled = false;
        }
    });
}


// ======================================================
// 14. FORGOT PASSWORD / RESET PASSWORD
// ======================================================

function bindPasswordReset() {

    on("#forgotPassword", "click", () => {

        $("#resetRequestForm")?.reset();

        setHidden(
            "#resetRequestResult",
            true
        );

        $("#authForm").elements.password.value = "";

        hideAllPasswords();

        showAuthView("forgot");
    });

    on("[data-back-login]", "click", () => {

        resetToken = null;

        $("#authForm")?.reset();

        $("#resetRequestForm")?.reset();

        $("#newPasswordForm")?.reset();

        setHidden(
            "#resetRequestResult",
            true
        );

        setText("#authStatus", "");

        hideAllPasswords();

        showAuthView("login");
    });

    const requestForm = $("#resetRequestForm");

    if (requestForm) {

        requestForm.onsubmit = lockForm(

            requestForm,

            async () => {

                setText(
                    "#resetRequestError",
                    ""
                );

                const email =
                    requestForm.elements.email.value
                        .trim();

                try {

                    if (!email) {

                        throw new Error(
                            "Enter your email."
                        );
                    }

                    if (DEMO) {

                        setHTML(

                            "#resetRequestResult",

                            `
                            Demo mode: no email was sent.

                            <br>

                            <button
                                type="button"
                                class="text-btn"
                                id="previewPasswordReset"
                            >
                                Preview reset password form
                            </button>
                            `
                        );

                        setHidden(
                            "#resetRequestResult",
                            false
                        );

                        $("#previewPasswordReset").onclick =
                            () => {

                                $("#newPasswordForm")
                                    .reset();

                                showAuthView("reset");
                            };

                        return;
                    }

                    await forgotPassword({
                        email
                    });

                    setText(
                        "#resetRequestResult",

                        "If an account exists for this email, a password reset link will be sent. Check your inbox and spam folder."
                    );

                    setHidden(
                        "#resetRequestResult",
                        false
                    );

                } catch (error) {

                    setText(
                        "#resetRequestError",
                        error.message
                    );
                }
            }
        );
    }

    const resetForm = $("#newPasswordForm");

    if (resetForm) {

        resetForm.onsubmit = lockForm(

            resetForm,

            async () => {

                setText(
                    "#newPasswordError",
                    ""
                );

                const password =
                    resetForm.elements.password.value;

                const confirmPassword =
                    resetForm.elements.confirm.value;

                try {

                    if (
                        password.length
                        < CONFIG.passwordMinimum
                    ) {

                        throw new Error(
                            `Use at least ${CONFIG.passwordMinimum} characters.`
                        );
                    }

                    if (
                        password !== confirmPassword
                    ) {

                        throw new Error(
                            "Passwords do not match."
                        );
                    }

                    if (!DEMO) {

                        if (!resetToken) {

                            throw new Error(
                                "Invalid or missing reset token."
                            );
                        }

                        await resetPassword({

                            token: resetToken,

                            password
                        });
                    }

                    resetToken = null;

                    resetForm.reset();

                    hideAllPasswords();

                    showAuthView("login");

                    setText(

                        "#authStatus",

                        DEMO

                            ? "Demo reset completed. No real password was changed."

                            : "Password updated. Please log in."
                    );

                } catch (error) {

                    setText(
                        "#newPasswordError",
                        error.message
                    );
                }
            }
        );
    }
}


// ======================================================
// 15. NAVIGATION
// ======================================================

const views = {
    Dashboard: ".dashboard",

    Tasks: "#tasksPage",

    Timeline: "#timelinePage",

    "Brain Dump": "#notesPage",

    Agent: "#agentPage"
};

const subtitles = {

    Dashboard:
        "Less planning. More progress. Your adaptive academic command center.",

    Tasks:
        "Organize assignments and their microtasks.",

    Timeline:
        "View scheduled tasks, classes and events in one place.",

    "Brain Dump":
        "Capture ideas, notes and messy thoughts before organizing them.",

    Agent:
        "Coordinate planning, approvals and action results with your StudySync assistant."
};

function navigate(view) {

    if (
        !user
        || !Object.hasOwn(views, view)
    ) {
        return;
    }

    currentView = view;

    setFocusMode(false);

    Object.entries(views).forEach(
        ([name, selector]) => {

            setHidden(
                selector,
                name !== view
            );
        }
    );

    $$(".nav[data-view]").forEach(button => {

        const active =

            button.dataset.view === view

            || (
                view === "Tasks"

                && button.dataset.view
                    === "Dashboard"
            );

        button.classList.toggle(
            "active",
            active
        );

        if (active) {

            button.setAttribute(
                "aria-current",
                "page"
            );

        } else {

            button.removeAttribute(
                "aria-current"
            );
        }
    });

    setText(
        ".heading h1",

        view === "Dashboard"

            ? "Executive Workspace"

            : view === "Agent"

                ? "Agent Command"

                : view
    );

    setText(
        "#pageSubtitle",
        subtitles[view]
    );

    setHidden(
        "#profileDropdown",
        true
    );

    $("#profileButton")?.setAttribute(
        "aria-expanded",
        "false"
    );

    if (view === "Timeline") {
        void loadCalendar();
    }

    if (
        view === "Brain Dump"

        && selectedNote == null

        && !noteDirty

        && state.notes.length
    ) {

        openNote(
            state.notes[0].id
        );
    }

    renderAll();

    if (
        view === "Agent"
        || view === "Dashboard"
    ) {

        const chat = view === "Agent"

            ? $("#fullChat")

            : $("#chat");

        if (chat) {
            chat.scrollTop = chat.scrollHeight;
        }
    }
}

function bindDashTabs() {

    const dashboard = $(".dashboard");

    function selectTab(id) {

        dashboard.dataset.tab = id;

        $$(".dash-tabs button").forEach(item => {
            item.setAttribute(
                "aria-pressed",
                String(item.dataset.tab === id)
            );
        });
    }

    on(".dash-tabs button", "click", event => {
        selectTab(event.currentTarget.dataset.tab);
    });

    // Phone to desktop: the timer is always visible there,
    // so fall back to the Today card.

    window.matchMedia(
        "(min-width: 901px) and (min-height: 651px)"
    ).addEventListener("change", event => {

        if (
            event.matches
            && dashboard.dataset.tab === "focusPanel"
        ) {
            selectTab("schedulePanel");
        }
    });
}

function bindNavigation() {

    on(
        ".nav[data-view]",
        "click",

        event => {

            navigate(
                event.currentTarget.dataset.view
            );
        }
    );

    on(
        "[data-open-page]",
        "click",

        event => {

            navigate(
                event.currentTarget.dataset.openPage
            );
        }
    );
}


// ======================================================
// 16. PROFILE DROPDOWN
// ======================================================

function bindProfile() {

    on("#profileButton", "click", () => {

        const dropdown =
            $("#profileDropdown");

        dropdown.hidden = !dropdown.hidden;

        $("#profileButton").setAttribute(
            "aria-expanded",

            String(!dropdown.hidden)
        );
    });

    document.addEventListener(
        "click",

        event => {

            if (
                !event.target.closest(
                    ".profile-menu"
                )
            ) {

                setHidden(
                    "#profileDropdown",
                    true
                );

                $("#profileButton")?.setAttribute(
                    "aria-expanded",
                    "false"
                );
            }
        }
    );
}


// ======================================================
// 17. DEMO SCHEDULING ENGINE
// ======================================================

// The server is authoritative in production.
// This scheduling engine is for demo mode only.

function planSchedule() {

    if (!DEMO) {
        return 0;
    }

    // Keep completed study sessions.
    // Remove only unfinished generated sessions.

    state.events = state.events.filter(event =>

        event.type !== "Study"

        || !event.generated

        || eventCompleted(event)
    );

    let unscheduled = 0;

    const priorityRank = {
        High: 0,
        Medium: 1,
        Low: 2
    };

    const tasks = [...state.tasks]

        .filter(task => !isCompleted(task))

        .sort((a, b) =>

            a.due.localeCompare(b.due)

            || priorityRank[a.priority]
                - priorityRank[b.priority]
        );

    const now = new Date();

    const currentMinute =
        now.getHours() * 60
        + now.getMinutes();

    for (const task of tasks) {

        const pending = task.microtasks.filter(
            microtask => !isCompleted(microtask)
        );

        for (const microtask of pending) {

            let scheduled = false;

            for (
                let offset = 0;

                offset < 30 && !scheduled;

                offset++
            ) {

                const date = dayOffset(offset);

                if (
                    task.due
                    && date > task.due
                ) {
                    break;
                }

                let start = timeToMinutes(
                    state.settings.start
                );

                const end = timeToMinutes(
                    state.settings.end
                );

                if (offset === 0) {

                    start = Math.max(

                        start,

                        Math.ceil(
                            currentMinute / 30
                        ) * 30
                    );
                }

                for (
                    let minute = start;

                    minute + 30 <= end;

                    minute += 30
                ) {

                    const occupied =
                        state.events.some(event =>

                            event.date === date

                            && minute
                                < timeToMinutes(
                                    event.end
                                )

                            && minute + 30
                                > timeToMinutes(
                                    event.start
                                )
                        );

                    if (occupied) {
                        continue;
                    }

                    state.events.push({

                        id: `study-${task.id}-${microtask.id}`,

                        taskId: task.id,

                        microtaskId: microtask.id,

                        title:
                            `${task.title} · ${microtask.title}`,

                        date,

                        start: minutesToTime(minute),

                        end: minutesToTime(minute + 30),

                        type: "Study",

                        generated: true,

                        done: false
                    });

                    microtask.date = date;

                    scheduled = true;

                    break;
                }
            }

            if (!scheduled) {

                microtask.date = "";

                unscheduled++;
            }
        }
    }

    calendarEvents = null;

    saveState();

    return unscheduled;
}


// ======================================================
// 18. POMODORO TIMER
// ======================================================

let duration = 25 * 60;

let remaining = duration;

let running = false;

let timerInterval = null;

let timerDeadline = null;

function updateTimer() {

    const minutes =
        Math.floor(remaining / 60);

    const seconds = remaining % 60;

    setText(
        "#timerText",

        `${String(minutes).padStart(2, "0")}:`

        + `${String(seconds).padStart(2, "0")}`
    );

    $("#timerRing")?.style.setProperty(

        "--progress",

        `${remaining / duration * 100}%`
    );

    setText(
        "#startTimer",

        running ? "⏸Pause" : "▶ Start"
    );
}

function stopTimer() {

    running = false;

    clearInterval(timerInterval);

    timerInterval = null;

    timerDeadline = null;

    updateTimer();
}

function bindTimer() {

    on("#startTimer", "click", () => {

        if (running) {

            remaining = Math.max(

                0,

                Math.ceil(
                    (timerDeadline - Date.now())
                    / 1000
                )
            );

            stopTimer();

            return;
        }

        if (remaining === 0) {
            remaining = duration;
        }

        running = true;

        timerDeadline =
            Date.now() + remaining * 1000;

        updateTimer();

        timerInterval = setInterval(() => {

            remaining = Math.max(

                0,

                Math.ceil(
                    (timerDeadline - Date.now())
                    / 1000
                )
            );

            updateTimer();

            if (remaining === 0) {

                stopTimer();

                showToast(
                    "Session complete! Take a break."
                );
            }

        }, 250);
    });

    on("#breakTimer", "click", () => {

        stopTimer();

        duration = 5 * 60;

        remaining = duration;

        setText(
            "#timerMode",
            "SHORT BREAK"
        );

        updateTimer();
    });

    on("#resetTimer", "click", () => {

        stopTimer();

        duration = 25 * 60;

        remaining = duration;

        setText(
            "#timerMode",
            "DEEP WORK"
        );

        updateTimer();
    });
}


// ======================================================
// 19. DASHBOARD RENDERING
// ======================================================

function pendingTasks() {

    return [...state.tasks]

        .filter(task => !isCompleted(task))

        .sort((a, b) =>

            a.due.localeCompare(b.due)
        );
}

function renderDashboard() {

    const unfinished = pendingTasks();

    const current = unfinished[0];

    const microtask = current?.microtasks.find(
        item => !isCompleted(item)
    );

    setText(
        "#taskCount",

        tasksLoaded

            ? `${unfinished.length} tasks remaining`

            : "Tasks unavailable"
    );

    setText(
        "#currentTask",

        tasksLoaded

            ? microtask?.title
                || current?.title
                || "All caught up!"

            : "Tasks unavailable"
    );

    setText(

        "#todayLabel",

        new Date().toLocaleDateString(
            "en-US",

            {
                weekday: "short",

                month: "short",

                day: "numeric"
            }
        )
    );

    renderSchedule();

    renderTasks();

    renderCalendar();

    renderNotes();

    renderAgentSidebar();
}

function renderAll() {

    renderDashboard();

    renderChat();

    if (currentView === "Brain Dump") {
        renderNoteInsights();
    }
}


// ======================================================
// 20. DASHBOARD SCHEDULE
// ======================================================

function eventCompleted(event) {

    if (isCompleted(event)) {
        return true;
    }

    if (event.taskId == null) {
        return false;
    }

    const task = state.tasks.find(
        item =>
            String(item.id)
            === String(event.taskId)
    );

    if (!task) return false;

    if (isCompleted(task)) {
        return true;
    }

    if (event.microtaskId != null) {

        const microtask =
            task.microtasks.find(
                item =>

                    String(item.id)

                    === String(event.microtaskId)
            );

        return isCompleted(microtask);
    }

    return false;
}

function scheduleItem(event) {

    const completed =
        eventCompleted(event);

    return `

        <div class="schedule-item ${
            completed ? "completed" : ""
        }">

            <span class="schedule-dot"></span>

            <div class="schedule-detail">

                <strong>
                    ${esc(eventTitle(event))}
                </strong>

                <small>

                    ${esc(event.type || "Event")}

                    ${
                        completed

                            ? " · Completed"

                            : ""
                    }

                </small>

            </div>

            <span class="schedule-time">
                ${esc(displayTime(event.start))}
            </span>

        </div>
    `;
}

function renderSchedule() {

    if (!DEMO && !CONFIG.calendarAPI) {

        setHTML(

            "#scheduleList",

            empty(
                "Calendar backend is not enabled."
            )
        );

        return;
    }

    const events = state.events

        .filter(event =>

            event.date === dayOffset(0)
        )

        .sort((a, b) =>

            String(a.start).localeCompare(
                String(b.start)
            )
        );

    setHTML(

        "#scheduleList",

        events.map(scheduleItem).join("")

        || empty("No events scheduled today.")
    );
}


// ======================================================
// 21. TASK AND MICROTASK RENDERING
// ======================================================

function taskCard(task, full = false) {

    const id = esc(task.id);

    const done = isCompleted(task);
        const dueLabel = task.due
        ? "Due " + new Date(task.due + "T12:00:00")
            .toLocaleDateString("en-US", { month: "short", day: "numeric" })
        : "No due date";

    const microtasks = task.microtasks.map(
        microtask => `

            <div class="micro-row">

                <label>

                    <input
                        type="checkbox"

                        data-micro="${
                            esc(microtask.id)
                        }"

                        data-parent="${id}"

                        ${
                            isCompleted(microtask)

                                ? "checked"

                                : ""
                        }

                        ${
                            !DEMO && (
                                !CONFIG.microtaskAPI
                                || microtask.id == null
                            )

                                ? "disabled"

                                : ""
                        }
                    >

                    <span ${
                        isCompleted(microtask)

                            ? 'style="text-decoration:line-through"'

                            : ""
                    }>

                        ${esc(microtask.title)}

                    </span>

                </label>

                <small>
                    ${esc(microtask.date || "")}
                </small>

            </div>

        `
    ).join("");

    return `

        <article class="task-card p-${esc(String(task.priority).toLowerCase())}${done ? " done" : ""}">

            <div class="toolbar">

                <label>

                    <input
                        type="checkbox"

                        data-complete="${id}"

                        ${done ? "checked" : ""}

                        ${
                            !DEMO
                            && !CONFIG.taskMutations

                                ? "disabled"

                                : ""
                        }
                    >

                    <strong ${
                        done

                            ? 'style="text-decoration:line-through"'

                            : ""
                    }>
                        ${esc(task.title)}
                    </strong>

                </label>

                <div class="toolbar">

                    <button
                        class="text-btn"
                        data-edit="${id}"

                        ${
                            !DEMO
                            && !CONFIG.taskMutations

                                ? "disabled"

                                : ""
                        }
                    >
                        Edit
                    </button>

                    <button
                        class="delete-btn"
                        data-delete="${id}"

                        ${
                            !DEMO
                            && !CONFIG.taskMutations

                                ? "disabled"

                                : ""
                        }
                    >
                        Delete
                    </button>

                </div>

            </div>

            <div class="task-meta">
                <span class="chip">${esc(dueLabel)}</span>
                <span class="chip">${esc(task.hours)}h</span>
                <span class="chip chip-priority">${esc(task.priority)}</span>
                ${
                    task.microtasks.length
                        ? `<span class="chip">${task.microtasks.length} steps</span>`
                        : ""
                }
            </div>

            ${
                microtasks

                    ? `
                        <div class="micro-list">
                            ${microtasks}
                        </div>
                    `

                    : full

                        ? empty("No microtasks yet.")

                        : ""
            }

        </article>
    `;
}

function renderTasks() {

    const tasks = [...state.tasks]

        .sort((a, b) =>

            Number(isCompleted(a))

            - Number(isCompleted(b))

            || a.due.localeCompare(b.due)
        );

    setHTML(

        "#priorityList",

        tasks.slice(0, 6)

            .map(task => taskCard(task))

            .join("")

        || empty(

            tasksLoaded

                ? "No tasks yet."

                : "Tasks unavailable."
        )
    );

    setHTML(

        "#allTasks",

        (filteredTasks ?? tasks)

            .map(task => taskCard(task, true))

            .join("")

        || empty("No matching tasks.")
    );

    const current = pendingTasks()[0];

    const canComplete =

        DEMO

        || (
            current?.microtasks.some(
                microtask =>
                    !isCompleted(microtask)
            )

                ? CONFIG.microtaskAPI

                : CONFIG.taskMutations
        );

    if ($("#completeTask")) {

        $("#completeTask").disabled =

            !current || !canComplete;
    }
}


// ======================================================
// 22. ADD / EDIT TASK DIALOG
// ======================================================

function openTask(id = null) {

    const form = $("#taskForm");

    const dialog = $("#taskDialog");

    if (!form || !dialog) return;

    const task = state.tasks.find(
        item =>
            String(item.id) === String(id)
    );

    editingTask = id;

    form.reset();

    form.elements.title.value =
        task?.title || "";

    form.elements.due.value =
        task?.due || dayOffset(2);

    form.elements.hours.value =
        task?.hours || 2;

    form.elements.priority.value =
        task?.priority || "Medium";

    form.querySelector("h2").textContent =

        task ? "Edit assignment" : "Add an assignment";

    form.querySelector(
        '[type="submit"]'
    ).textContent =

        task ? "Save changes" : "Create & auto-plan";

    if (!dialog.open) {
        dialog.showModal();
    }
}

function buildMicrotasks(hours) {

    return Array.from(

        {
            length: Math.ceil(hours * 2)
        },

        (_, index) => ({

            id: uid(),

            title: `Study block ${index + 1}`,

            done: false,

            status: "Pending",

            date: ""
        })
    );
}

async function createTask(task) {

    if (DEMO) {

        const newTask = normalizeTask({

            ...task,

            id: uid(),

            status: "Pending",

            microtasks: buildMicrotasks(
                task.hours
            )
        });

        state.tasks.push(newTask);

        tasksLoaded = true;

        planSchedule();

        saveState();

        return newTask;
    }

    await createTaskInDatabase(task);

    return null;
}


// ======================================================
// 23. TASK UPDATE AND DELETE
// ======================================================

async function mutateTask(id, changes) {

    if (DEMO) {

        const task = state.tasks.find(

            item =>
                String(item.id) === String(id)
        );

        if (!task) {

            throw new Error(
                "Task not found."
            );
        }

        Object.assign(task, changes);

        if (changes.status !== undefined) {

            task.done =

                String(changes.status)
                    .toLowerCase()

                    === "completed";

            task.microtasks.forEach(microtask => {

                microtask.done = task.done;

                microtask.status = task.done

                    ? "Completed"

                    : "Pending";
            });

            state.events.forEach(event => {

                if (
                    String(event.taskId)
                    === String(task.id)
                ) {

                    event.done = task.done;
                }
            });
        }

        if (changes.hours !== undefined) {

            const count = Math.ceil(
                task.hours * 2
            );

            const completed = task.microtasks.filter(
                isCompleted
            );

            const pending = task.microtasks.filter(
                item => !isCompleted(item)
            );

            task.microtasks = [

                ...completed,

                ...pending.slice(

                    0,

                    Math.max(
                        0,
                        count - completed.length
                    )
                )
            ];

            while (
                task.microtasks.length < count
            ) {

                task.microtasks.push({

                    id: uid(),

                    title:
                        `Study block ${task.microtasks.length + 1}`,

                    done: false,

                    status: "Pending"
                });
            }
        }

        planSchedule();

        saveState();

        return;
    }

    requireFeature(
        CONFIG.taskMutations,
        "Task update"
    );

    await updateTaskInDatabase(
        id,
        changes
    );
}

async function removeTask(id) {

    if (DEMO) {

        state.tasks = state.tasks.filter(
            task =>
                String(task.id) !== String(id)
        );

        state.events = state.events.filter(
            event =>
                String(event.taskId) !== String(id)
        );

        planSchedule();

        saveState();

        return;
    }

    requireFeature(
        CONFIG.taskMutations,
        "Task deletion"
    );

    await deleteTaskFromDatabase(id);
}


// ======================================================
// 24. MICROTASK COMPLETION
// ======================================================

async function updateMicrotask(
    taskId,
    microtaskId,
    completed
) {

    if (DEMO) {

        const task = state.tasks.find(
            item =>
                String(item.id) === String(taskId)
        );

        const microtask = task?.microtasks.find(
            item =>

                String(item.id)

                === String(microtaskId)
        );

        if (!microtask) {

            throw new Error(
                "Microtask not found."
            );
        }

        microtask.done = completed;

        microtask.status = completed

            ? "Completed"

            : "Pending";

        state.events.forEach(event => {

            if (

                String(event.taskId)
                    === String(taskId)

                && String(event.microtaskId)
                    === String(microtaskId)
            ) {

                event.done = completed;
            }
        });

        task.done =

            task.microtasks.length > 0

            && task.microtasks.every(
                isCompleted
            );

        task.status = task.done

            ? "Completed"

            : "Pending";

        planSchedule();

        saveState();

        return;
    }

    requireFeature(

        CONFIG.microtaskAPI,

        "Microtask update"
    );

    await requestAPI(

        `${API.tasks}/${encodeURIComponent(taskId)}`

        + `/microtasks/${encodeURIComponent(microtaskId)}`,

        "PATCH",

        {
            status: completed

                ? "Completed"

                : "Pending"
        }
    );
}

async function refreshTasksAndCalendar() {

    filteredTasks = null;

    calendarEvents = null;

    if (!DEMO) {

        await loadTasksFromDatabase();

        if (CONFIG.calendarAPI) {
            await loadEvents();
        }
    }

    renderAll();

    if (currentView === "Timeline") {
        await loadCalendar();
    }
}


// ======================================================
// 25. TASK EVENT LISTENERS
// ======================================================

function bindTaskManagement() {

    on("#addTask, [data-add]", "click", () => {

        openTask();
    });

    on("#cancelTask", "click", () => {

        $("#taskDialog")?.close();
    });

    const form = $("#taskForm");

    if (form) {

        form.onsubmit = lockForm(

            form,

            async () => {

                if (tasksBusy) return;

                const data = new FormData(form);

                const task = {

                    title: String(
                        data.get("title") || ""
                    ).trim(),

                    due: String(
                        data.get("due") || ""
                    ),

                    hours: Number(
                        data.get("hours")
                    ),

                    priority: String(
                        data.get("priority")
                        || "Medium"
                    )
                };

                if (

                    !task.title

                    || !validDate(task.due)

                    || (
                        editingTask == null
                        && task.due < dayOffset(0)
                    )

                    || !Number.isFinite(task.hours)

                    || task.hours < 0.5

                    || task.hours > 40
                ) {

                    throw new Error(
                        "Enter valid task information."
                    );
                }

                tasksBusy = true;

                try {

                    if (editingTask == null) {

                        await createTask(task);

                    } else {

                        await mutateTask(
                            editingTask,
                            task
                        );
                    }

                    $("#taskDialog").close();

                    form.reset();

                    editingTask = null;

                    try {

                        await refreshTasksAndCalendar();

                        showToast(

                            DEMO

                                ? "Demo task saved."

                                : "Task added successfully"
                        );

                    } catch (error) {

                        showToast(

                            "Task saved, but refresh failed.",

                            true
                        );
                    }

                } finally {
                    tasksBusy = false;
                }
            }
        );
    }

    for (const selector of [
        "#priorityList",
        "#allTasks"
    ]) {

        const container = $(selector);

        if (!container) continue;

        container.onclick = async event => {

            const button =
                event.target.closest(
                    "button[data-edit], button[data-delete]"
                );

            if (
                !button
                || button.disabled
                || tasksBusy
            ) {
                return;
            }

            if (button.dataset.edit !== undefined) {

                openTask(
                    button.dataset.edit
                );

                return;
            }

            if (!confirm("Delete this task?")) {
                return;
            }

            tasksBusy = true;

            button.disabled = true;

            try {

                await removeTask(
                    button.dataset.delete
                );

                await refreshTasksAndCalendar();

                showToast("Task deleted.");

            } catch (error) {
                fail(error);

            } finally {

                tasksBusy = false;

                button.disabled = false;
            }
        };

        container.onchange = async event => {

            const checkbox = event.target;

            if (
                !checkbox.matches(
                    "[data-complete], [data-micro]"
                )
            ) {
                return;
            }

            if (tasksBusy) {

                renderTasks();

                return;
            }

            const checked = checkbox.checked;

            tasksBusy = true;

            checkbox.disabled = true;

            try {

                if (
                    checkbox.dataset.micro
                    !== undefined
                ) {

                    await updateMicrotask(

                        checkbox.dataset.parent,

                        checkbox.dataset.micro,

                        checked
                    );

                } else {

                    await mutateTask(

                        checkbox.dataset.complete,

                        {
                            status: checked

                                ? "Completed"

                                : "Pending"
                        }
                    );
                }

                await refreshTasksAndCalendar();

            } catch (error) {

                checkbox.checked = !checked;

                fail(error);

            } finally {

                checkbox.disabled = false;

                tasksBusy = false;
            }
        };
    }

    on("#completeTask", "click", async () => {

        if (tasksBusy) return;

        const task = pendingTasks()[0];

        if (!task) {

            showToast("No unfinished tasks.");

            return;
        }

        tasksBusy = true;

        try {

            const microtask =
                task.microtasks.find(
                    item => !isCompleted(item)
                );

            if (microtask) {

                await updateMicrotask(

                    task.id,

                    microtask.id,

                    true
                );

            } else {

                await mutateTask(

                    task.id,

                    {
                        status: "Completed"
                    }
                );
            }

            await refreshTasksAndCalendar();

            showToast("Task completed.");

        } catch (error) {
            fail(error);

        } finally {
            tasksBusy = false;
        }
    });

    bindTaskFilter();
}


// ======================================================
// 26. ASYNC TASK FILTERING
// ======================================================

function bindTaskFilter() {

    const form = $("#taskFilter");

    if (!form) return;

    form.onsubmit = lockForm(

        form,

        async () => {

            const token = ++taskFilterRequest;

            const data = new FormData(form);

            const search = String(
                data.get("search") || ""
            ).trim();

            const status = String(
                data.get("status") || ""
            );

            let tasks = state.tasks;

            if (!DEMO) {

                const query = new URLSearchParams({

                    search,

                    status
                });

                tasks = extractArray(

                    await requestAPI(
                        `${API.tasks}?${query}`
                    ),

                    "tasks"
                ).map(normalizeTask);
            }

            if (
                token !== taskFilterRequest
                || !user
            ) {
                return;
            }

            // Apply local filtering as well,
            // in case the endpoint returns all tasks.

            filteredTasks = tasks.filter(task => {

                const matchSearch =
                    task.title.toLowerCase()
                        .includes(
                            search.toLowerCase()
                        );

                const matchStatus =

                    !status

                    || (
                        isCompleted(task)

                            ? "completed"

                            : "pending"
                    ) === status.toLowerCase();

                return matchSearch
                    && matchStatus;
            });

            renderTasks();
        }
    );
}


// ======================================================
// 27. CALENDAR DATA
// ======================================================

async function loadEvents() {

    if (DEMO) return;

    requireFeature(
        CONFIG.calendarAPI,
        "Calendar"
    );

    const result = await requestAPI(
        API.events
    );

    state.events = extractArray(
        result,
        "events"
    );

    calendarEvents = null;

    renderSchedule();

    renderCalendar();
}

async function loadSettings() {

    if (DEMO) return;

    requireFeature(
        CONFIG.settingsAPI,
        "Planning settings"
    );

    const result = await requestAPI(
        API.settings
    );

    state.settings = {
        start: result.start,
        end: result.end
    };
}

async function loadCalendar() {

    const token = ++calendarRequest;

    calendarEvents = null;

    renderCalendar();

    if (
        DEMO
        || !CONFIG.calendarAPI
        || !user
    ) {
        return;
    }

    try {

        const first = new Date(

            calendarMonth.getFullYear(),

            calendarMonth.getMonth(),

            1
        );

        first.setDate(
            1 - first.getDay()
        );

        const last = new Date(first);

        last.setDate(
            first.getDate() + 41
        );

        const query = new URLSearchParams({

            from: toISO(first),

            to: toISO(last),

            type: $("#eventFilter")?.value || ""
        });

        const result = await requestAPI(

            `${API.events}?${query}`
        );

        if (
            token !== calendarRequest
            || !user
        ) {
            return;
        }

        calendarEvents = extractArray(

            result,

            "events"
        );

        renderCalendar();

    } catch (error) {
        fail(error);
    }
}

function eventCategory(event) {

    const category = String(

        event.type || ""
    ).toLowerCase();

    return [
        "study",
        "class",
        "work",
        "booked"
    ].includes(category)

        ? category

        : "other";
}

// Show tasks with a due date on the calendar
function taskDueEvents() {

    return state.tasks
        .filter(task => task.due)
        .map(task => ({
            id: `due-${task.id}`,
            taskId: task.id,
            title: `Due: ${task.title}`,
            date: task.due,
            start: "",
            end: "",
            type: "Task",
            description: `${task.priority} priority · ${task.hours}h estimated`
        }));
}

function visibleCalendarEvents() {

    const type =
        $("#eventFilter")?.value || "";

    const status =
        $("#eventStatus")?.value || "";

    return [...(calendarEvents ?? state.events), ...taskDueEvents()]

        .filter(event => {

            const typeMatches =

                !type

                || String(event.type).toLowerCase()

                    === type.toLowerCase();

            const completed =
                eventCompleted(event);

            const statusMatches =

                !status

                || (
                    status === "completed"
                    && completed
                )

                || (
                    status === "pending"
                    && !completed
                );

            return typeMatches
                && statusMatches;
        });
}


// ======================================================
// 28. MONTHLY CALENDAR
// ======================================================

function renderCalendar() {

    if (!$("#calendar")) return;

    const year =
        calendarMonth.getFullYear();

    const month =
        calendarMonth.getMonth();

    setText(

        "#monthLabel",

        calendarMonth.toLocaleDateString(

            "en-US",

            {
                month: "long",
                year: "numeric"
            }
        )
    );

    const first = new Date(
        year,
        month,
        1
    );

    first.setDate(
        1 - first.getDay()
    );

    const events = visibleCalendarEvents();

    let html = [
        "Sun",
        "Mon",
        "Tue",
        "Wed",
        "Thu",
        "Fri",
        "Sat"
    ].map(day => `

        <div class="weekday">
            ${day}
        </div>

    `).join("");

    for (let index = 0; index < 42; index++) {

        const date = new Date(first);

        date.setDate(
            first.getDate() + index
        );

        const iso = toISO(date);

        const dayEvents = events

            .filter(event =>
                event.date === iso
            )

            .sort((a, b) =>

                String(a.start).localeCompare(
                    String(b.start)
                )
            );

        html += `

            <div class="day-cell

                ${
                    date.getMonth() !== month

                        ? "outside"

                        : ""
                }

                ${
                    iso === dayOffset(0)

                        ? "today"

                        : ""
                }

                ${
                    iso === selectedDate

                        ? "selected"

                        : ""
                }

            ">

                <button
                    class="day-number text-btn"

                    data-date="${iso}"

                    aria-label="${iso}"

                    aria-pressed="${
                        iso === selectedDate
                    }"
                >

                    ${date.getDate()}

                </button>

                <div class="day-events">

                    ${
                        dayEvents.slice(0, 3)

                            .map(event => `

                                <button

                                    class="event-chip

                                        ${eventCategory(event)}

                                        ${
                                            eventCompleted(event)

                                                ? "completed"

                                                : ""
                                        }
                                    "

                                    data-event="${esc(event.id)}"

                                    data-event-date="${iso}"

                                    title="${esc(eventTitle(event))}"
                                >

                                    <strong>
                                        ${esc(eventTitle(event))}
                                    </strong>

                                    <small>
                                        ${esc(eventTime(event))}
                                    </small>

                                </button>

                            `).join("")
                    }

                    ${
                        dayEvents.length > 3

                            ? `
                                <button

                                    class="more-events"

                                    data-date="${iso}"
                                >

                                    +${dayEvents.length - 3} more

                                </button>
                            `

                            : ""
                    }

                </div>

            </div>
        `;
    }

    setHTML("#calendar", html);

    $$("[data-event-type]").forEach(button => {

        button.classList.toggle(

            "active",

            button.dataset.eventType
                === $("#eventFilter").value
        );
    });

    renderEventDetails();
}


// ======================================================
// 29. CALENDAR EVENT DETAILS
// ======================================================

function renderEventDetails(eventId = null) {

    const list = visibleCalendarEvents()

        .filter(event =>

            eventId != null

                ? String(event.id)
                    === String(eventId)

                : event.date === selectedDate
        )

        .sort((a, b) =>

            String(a.start).localeCompare(
                String(b.start)
            )
        );

    const label = new Date(

        `${selectedDate}T12:00:00`

    ).toLocaleDateString(

        "en-US",

        {
            weekday: "short",
            month: "short",
            day: "numeric",
            year: "numeric"
        }
    );

    const completed =
        list.filter(eventCompleted).length;

    setHTML(

        "#eventDetail",

        `
        <div class="selected-date">
            ▣ ${esc(label)}
        </div>

        <p class="muted">

            ${list.length} events

            · ${completed} completed

        </p>

        ${
            list.map(event => `

                <article class="event-card

                    ${eventCategory(event)}

                    ${
                        eventCompleted(event)

                            ? "completed"

                            : ""
                    }
                ">

                    <div class="panel-head">

                        <h3 class="event-title">
                            ${esc(eventTitle(event))}
                        </h3>

                        <span class="category-tag

                            ${eventCategory(event)}
                        ">

                            ${esc(event.type || "Event")}

                        </span>

                    </div>

                    <p class="event-time">

                        ◷ ${esc(eventTime(event))}

                    </p>

                    <p class="event-description">

                        ${esc(event.description || "")}

                    </p>

                    ${
                        eventCompleted(event)

                            ? `
                                <p class="completion-label">
                                    ✓ Completed
                                </p>
                            `

                            : ""
                    }

                </article>

            `).join("")

            || empty(

                !DEMO && !CONFIG.calendarAPI

                    ? "Calendar backend is not enabled."

                    : "No events on this date."
            )
        }
        `
    );
}

function changeMonth(offset) {

    calendarMonth = new Date(

        calendarMonth.getFullYear(),

        calendarMonth.getMonth() + offset,

        1
    );

    selectedDate =
        toISO(calendarMonth);

    void loadCalendar();
}

function bindCalendar() {

    on("#prevMonth", "click", () => {
        changeMonth(-1);
    });

    on("#nextMonth", "click", () => {
        changeMonth(1);
    });

    on("#todayMonth", "click", () => {

        calendarMonth = new Date();

        selectedDate = dayOffset(0);

        void loadCalendar();
    });

    on("#eventFilter", "change", () => {

        void loadCalendar();
    });

    on("#eventStatus", "change", () => {

        renderCalendar();
    });

    on("[data-event-type]", "click", event => {

        const type =
            event.currentTarget.dataset.eventType;

        const filter =
            $("#eventFilter");

        filter.value = filter.value === type

            ? ""

            : type;

        void loadCalendar();
    });

    on("#calendar", "click", event => {

        const button = event.target.closest(
            "[data-date], [data-event]"
        );

        if (!button) return;

        if (button.dataset.date) {

            selectedDate =
                button.dataset.date;

            renderCalendar();

            return;
        }

        if (button.dataset.eventDate) {

            selectedDate =
                button.dataset.eventDate;
        }

        renderCalendar();

        renderEventDetails(
            button.dataset.event
        );
    });
}


// ======================================================
// 30. NOTES REST API
// ======================================================

async function loadNotes() {

    if (DEMO) return;

    requireFeature(
        CONFIG.notesAPI,
        "Notes"
    );

    const result = await requestAPI(
        API.notes
    );

    state.notes = extractArray(
        result,
        "notes"
    ).map(normalizeNote);

    renderNotes();
}

async function persistNote(
    id,
    title,
    body,
    metadata = {}
) {

    const payload = {

        title,

        body,

        category:
            metadata.category || "Other",

        tags: metadata.tags || [],

        favorite:
            metadata.favorite === true
    };

    if (DEMO) {

        const note = {

            ...payload,

            id: id ?? uid(),

            updatedAt: new Date().toISOString()
        };

        const index = state.notes.findIndex(
            item =>

                String(item.id)

                === String(note.id)
        );

        if (index < 0) {

            state.notes.push(note);

        } else {

            state.notes[index] = note;
        }

        if (!saveState()) {

            throw new Error(
                "Could not persist demo note."
            );
        }

        renderNotes();

        return note.id;
    }

    requireFeature(
        CONFIG.notesAPI,
        "Notes"
    );

    const result = await requestAPI(

        API.notes

        + (

            id == null

                ? ""

                : "/" + encodeURIComponent(id)
        ),

        id == null ? "POST" : "PUT",

        payload
    );

    const savedId =

        id

        ?? result.id

        ?? result.note?.id;

    if (savedId == null) {

        throw new Error(
            "Backend did not return the saved note ID."
        );
    }

    // Update local cache only after a successful write.

    const savedNote = normalizeNote({

        ...payload,

        ...(result.note || {}),

        id: savedId,

        updatedAt:

            result.note?.updatedAt

            || new Date().toISOString()
    });

    const index = state.notes.findIndex(
        note =>
            String(note.id) === String(savedId)
    );

    if (index < 0) {

        state.notes.push(savedNote);

    } else {

        state.notes[index] = savedNote;
    }

    renderNotes();

    return savedId;
}


// ======================================================
// 31. BRAIN DUMP NOTES LIST
// ======================================================

function categoryClass(category) {

    const value = String(

        category || "Other"

    ).toLowerCase();

    return [
        "study",
        "work",
        "ideas",
        "other"
    ].includes(value)

        ? value

        : "other";
}

function renderNotes() {

    const search = (

        $("#noteSearch")?.value || ""

    ).trim().toLowerCase();

    const category =
        $("#noteCategoryFilter")?.value || "";

    const notes = [...state.notes]

        .sort((a, b) =>

            String(b.updatedAt).localeCompare(
                String(a.updatedAt)
            )
        );

    const filtered = notes.filter(note => {

        const text =

            `${note.title} ${note.body} `

            + note.tags.join(" ");

        const matchesSearch =
            text.toLowerCase().includes(search);

        const matchesCategory =

            !category

            || (
                category === "favorite"

                    ? note.favorite

                    : note.category === category
            );

        return matchesSearch
            && matchesCategory;
    });

    setHTML(

        "#allNotes",

        filtered.map(note => `

            <button
                class="note-select ${
                    String(note.id)
                        === String(selectedNote)

                        ? "active"

                        : ""
                }"

                data-note="${esc(note.id)}"
            >

                <span class="note-card-header">

                    <span>
                        ▤ ${esc(note.title)}
                    </span>

                    <span>
                        ${note.favorite ? "★" : "☆"}
                    </span>

                </span>

                <span class="note-card-snippet">
                    ${esc(note.body.slice(0, 100))}
                </span>

                <span class="note-card-meta">

                    <span class="category-tag

                        ${categoryClass(note.category)}
                    ">

                        ${esc(note.category)}

                    </span>

                    <time>
                        ${
                            note.updatedAt

                                ? esc(
                                    new Date(note.updatedAt)
                                        .toLocaleString()
                                )

                                : ""
                        }
                    </time>

                </span>

            </button>

        `).join("")

        || empty(

            !DEMO && !CONFIG.notesAPI

                ? "Notes backend is not enabled."

                : "No matching notes."
        )
    );

    setHTML(

        "#noteList",

        notes.slice(0, 3)

            .map(note => `

                <button
                    class="note-select"

                    data-note="${esc(note.id)}"
                >

                    ${esc(note.title)}

                </button>

            `).join("")

        || empty("No saved notes.")
    );
}


// ======================================================
// 32. NOTE EDITOR
// ======================================================

function renderNoteMetadata() {

    if ($("#noteCategory")) {

        $("#noteCategory").value =
            currentNoteCategory;
    }

    setText(

        "#favoriteNote",

        currentNoteFavorite

            ? "★ Favorite"

            : "☆ Favorite"
    );

    setHTML(

        "#noteTags",

        currentNoteTags.map(

            (tag, index) => `

                <span class="category-tag">

                    ${esc(tag)}

                    <button
                        type="button"

                        class="text-btn"

                        data-remove-tag="${index}"

                        aria-label="Remove tag"
                    >
                        ×
                    </button>

                </span>

            `
        ).join("")
    );
}

function openNote(id = null) {

    clearTimeout(noteTimer);

    noteRevision++;

    selectedNote = id;

    const note = state.notes.find(

        item =>
            String(item.id) === String(id)
    );

    $("#noteTitle").value =
        note?.title || "";

    $("#noteBody").value =
        note?.body || "";

    currentNoteTags =
        note ? [...note.tags] : [];

    currentNoteCategory =
        note?.category || "Other";

    currentNoteFavorite =
        note?.favorite === true;

    noteDirty = false;

    setText(

        "#saveStatus",

        note ? "✓ Saved" : "New note"
    );

    renderNoteMetadata();

    renderNotes();

    renderNoteInsights();
}

async function switchNote(id) {

    try {

        clearTimeout(noteTimer);

        await noteQueue.catch(() => {});

        if (noteDirty) {

            const title =
                $("#noteTitle").value.trim();

            const body =
                $("#noteBody").value.trim();

            if (title && body) {

                await saveEditor();

            } else if (

                !confirm(
                    "Discard this unsaved note?"
                )
            ) {

                return;
            }
        }

        openNote(id);

    } catch (error) {
        fail(error);
    }
}


// ======================================================
// 33. NOTE AUTOSAVE
// ======================================================

function markNoteDirty() {

    noteRevision++;

    noteDirty = true;

    setText(
        "#saveStatus",
        "Unsaved changes"
    );

    clearTimeout(noteTimer);

    renderNoteInsights();

    if (

        selectedNote != null

        && $("#autosaveEnabled")?.checked

        && $("#noteTitle").value.trim()

        && $("#noteBody").value.trim()

        && (DEMO || CONFIG.notesAPI)
    ) {

        noteTimer = setTimeout(() => {

            saveEditor().catch(fail);

        }, 1000);
    }
}

async function saveEditor() {

    clearTimeout(noteTimer);

    const title =
        $("#noteTitle").value.trim();

    const body =
        $("#noteBody").value.trim();

    if (!title || !body) {

        throw new Error(
            "Enter a note title and content."
        );
    }

    requireFeature(
        CONFIG.notesAPI,
        "Notes"
    );

    const epoch = generation;

    const revision = noteRevision;

    const metadata = {

        category: currentNoteCategory,

        tags: [...currentNoteTags],

        favorite: currentNoteFavorite
    };

    setText(
        "#saveStatus",
        "Saving..."
    );

    const job = noteQueue

        .catch(() => {})

        .then(async () => {

            if (
                generation !== epoch
                || !user
            ) {
                return;
            }

            const id = selectedNote;

            const savedId = await persistNote(

                id,

                title,

                body,

                metadata
            );

            if (
                generation !== epoch
                || !user
            ) {
                return;
            }

            selectedNote = savedId;

            noteDirty =
                noteRevision !== revision;

            setText(

                "#saveStatus",

                noteDirty

                    ? "Unsaved changes"

                    : "✓ Saved"
            );

            renderNotes();

            if (
                noteDirty
                && $("#autosaveEnabled")?.checked
            ) {

                clearTimeout(noteTimer);

                noteTimer = setTimeout(() => {

                    saveEditor().catch(fail);

                }, 1000);
            }
        });

    noteQueue = job;

    try {

        await job;

    } catch (error) {

        if (generation === epoch) {

            noteDirty = true;

            setText(
                "#saveStatus",
                "Save failed"
            );
        }

        throw error;
    }
}


// ======================================================
// 34. BRAIN DUMP INSIGHTS
// ======================================================

// Local keyword rules.
// This is not a connected AI model.

function detectCategories(text) {

    const categories = [];

    if (
        /assignment|homework|exam|quiz|lecture|study/i
            .test(text)
    ) {
        categories.push("Study");
    }

    if (
        /work|meeting|internship|job|shift/i
            .test(text)
    ) {
        categories.push("Work");
    }

    if (
        /idea|concept|brainstorm/i.test(text)
    ) {
        categories.push("Ideas");
    }

    if (
        /algorithm|dijkstra|graph|bfs|dfs/i
            .test(text)
    ) {
        categories.push("Algorithms");
    }

    if (
        /project|implementation/i.test(text)
    ) {
        categories.push("Project");
    }

    if (
        /network|tcp|udp|routing/i.test(text)
    ) {
        categories.push("Networking");
    }

    return categories;
}

function renderNoteInsights() {

    const title =
        $("#noteTitle")?.value || "";

    const body =
        $("#noteBody")?.value || "";

    const categories = new Set([

        ...detectCategories(
            `${title} ${body}`
        ),

        ...currentNoteTags
    ]);

    setHTML(

        "#detectedCategories",

        [...categories].map(category => `

            <span class="category-tag

                ${categoryClass(category)}
            ">

                ${esc(category)}

            </span>

        `).join("")

        || empty("No categories detected.")
    );

    const items = body

        .split("\n")

        .map((line, index) => {

            const match = line.match(

                /^\s*(?:[-*]\s*)?\[([ xX])\]\s+(.+)$/
            );

            if (!match) return null;

            return {

                index,

                title: match[2],

                done:

                    match[1].toLowerCase() === "x"
            };
        })

        .filter(Boolean);

    setHTML(

        "#extractedItems",

        items.map(item => `

            <label class="extracted-item">

                <input
                    type="checkbox"

                    data-action-line="${item.index}"

                    ${item.done ? "checked" : ""}
                >

                <span ${
                    item.done

                        ? 'style="text-decoration:line-through"'

                        : ""
                }>

                    ${esc(item.title)}

                </span>

            </label>

        `).join("")

        || empty("Add a checklist to extract action items.")
    );
}


// ======================================================
// 35. NOTE FORMATTING TOOLBAR
// ======================================================

function bindNoteFormatting() {

    on(
        "[data-format]",
        "mousedown",

        event => {
            event.preventDefault();
        }
    );

    on(
        "[data-format]",
        "click",

        event => {

            const editor = $("#noteBody");

            const start = editor.selectionStart;

            const end = editor.selectionEnd;

            const text =
                editor.value.substring(start, end);

            let replacement = text;

            switch (
                event.currentTarget.dataset.format
            ) {

                case "bold":

                    replacement =
                        `**${text || "text"}**`;

                    break;

                case "italic":

                    replacement =
                        `*${text || "text"}*`;

                    break;

                case "underline":

                    replacement =
                        `<u>${text || "text"}</u>`;

                    break;

                case "code":

                    replacement =
                        "`" + (text || "code") + "`";

                    break;

                case "bullet":

                    replacement =
                        "- " + text;

                    break;

                case "numbered":

                    replacement =
                        "1. " + text;

                    break;

                case "check":

                    replacement =
                        "- [ ] " + text;

                    break;

                case "link": {

                    const link = prompt(
                        "Enter a website URL:"
                    );

                    if (!link) return;

                    try {

                        const url =
                            new URL(link);

                        if (
                            !["https:", "http:"]
                                .includes(url.protocol)
                        ) {

                            throw new Error(
                                "Unsupported URL."
                            );
                        }

                        replacement =

                            `[${text || "Link"}]`

                            + `(${url.href})`;

                    } catch (error) {

                        fail(error);

                        return;
                    }

                    break;
                }
            }

            editor.setRangeText(

                replacement,

                start,

                end,

                "end"
            );

            editor.focus();

            markNoteDirty();
        }
    );
}


// ======================================================
// 36. BRAIN DUMP EVENT LISTENERS
// ======================================================

function bindBrainDump() {

    on("#saveNote", "click", async () => {

        const button = $("#saveNote");

        const input = $("#brainInput");

        const body = input.value.trim();

        if (!body) {

            showToast(
                "Write a note first.",
                true
            );

            return;
        }

        button.disabled = true;

        try {

            const categories =
                detectCategories(body);

            await persistNote(

                null,

                body.slice(0, 60),

                body,

                {
                    category:

                        categories.find(category =>

                            [
                                "Study",
                                "Work",
                                "Ideas"
                            ].includes(category)
                        )

                        || "Other",

                    tags: categories
                }
            );

            input.value = "";

            showToast("Note saved.");

        } catch (error) {
            fail(error);

        } finally {
            button.disabled = false;
        }
    });

    on("#categorizeBtn", "click", () => {

        const input = $("#brainInput");

        const body = input.value.trim()

            .replace(
                /^\[(Study|Work|Ideas|Other)\]\s*/,
                ""
            );

        if (!body) {

            showToast(
                "Write a note first.",
                true
            );

            return;
        }

        const category =

            detectCategories(body)[0]

            || "Other";

        input.value =
            `[${category}] ${body}`;

        showToast(
            "Categorized using local rules."
        );
    });

    on("#noteSearch", "input", renderNotes);

    on(
        "#noteCategoryFilter",
        "change",
        renderNotes
    );

    on("#newNote", "click", () => {

        void switchNote(null);
    });

    on(
        "#allNotes, #noteList",
        "click",

        async event => {

            const button =
                event.target.closest(
                    "[data-note]"
                );

            if (!button) return;

            await switchNote(
                button.dataset.note
            );

            navigate("Brain Dump");
        }
    );

    const editor = $("#noteEditor");

    if (editor) {

        editor.onsubmit = lockForm(

            editor,

            saveEditor
        );

        editor.oninput = event => {

            if (

                event.target.id === "noteTitle"

                || event.target.id === "noteBody"
            ) {

                markNoteDirty();
            }
        };
    }

    on(
        "#noteCategory",
        "change",

        () => {

            currentNoteCategory =
                $("#noteCategory").value;

            markNoteDirty();
        }
    );

    on("#favoriteNote", "click", () => {

        currentNoteFavorite =
            !currentNoteFavorite;

        renderNoteMetadata();

        markNoteDirty();
    });

    on("#tagNote", "click", () => {

        const tag = prompt(
            "Enter a tag:"
        )?.trim().slice(0, 40);

        if (

            !tag

            || currentNoteTags.includes(tag)

            || currentNoteTags.length >= 20
        ) {
            return;
        }

        currentNoteTags.push(tag);

        renderNoteMetadata();

        markNoteDirty();
    });

    on("#noteTags", "click", event => {

        const button =
            event.target.closest(
                "[data-remove-tag]"
            );

        if (!button) return;

        currentNoteTags.splice(

            Number(button.dataset.removeTag),

            1
        );

        renderNoteMetadata();

        markNoteDirty();
    });

    on("#autosaveEnabled", "change", () => {

        clearTimeout(noteTimer);

        if (
            $("#autosaveEnabled").checked
            && noteDirty
        ) {

            markNoteDirty();
        }
    });

    on("#extractedItems", "change", event => {

        const checkbox =
            event.target.closest(
                "[data-action-line]"
            );

        if (!checkbox) return;

        const index = Number(
            checkbox.dataset.actionLine
        );

        const lines =
            $("#noteBody").value.split("\n");

        if (lines[index] === undefined) {
            return;
        }

        lines[index] = lines[index].replace(

            /\[[ xX]\]/,

            checkbox.checked

                ? "[x]"

                : "[ ]"
        );

        $("#noteBody").value =
            lines.join("\n");

        markNoteDirty();
    });

    bindNoteFormatting();

    bindDeleteNote();
}


// ======================================================
// 37. DELETE NOTE
// ======================================================

function bindDeleteNote() {

    on("#deleteNote", "click", async () => {

        if (selectedNote == null) {
            return;
        }

        if (!confirm("Delete this note?")) {
            return;
        }

        clearTimeout(noteTimer);

        try {

            await noteQueue.catch(() => {});

            const id = selectedNote;

            if (!DEMO) {

                requireFeature(
                    CONFIG.notesAPI,
                    "Notes"
                );

                await requestAPI(

                    `${API.notes}/${encodeURIComponent(id)}`,

                    "DELETE"
                );
            }

            state.notes = state.notes.filter(

                note =>

                    String(note.id)
                    !== String(id)
            );

            saveState();

            openNote(null);

            showToast("Note deleted.");

        } catch (error) {
            fail(error);
        }
    });
}


// ======================================================
// 38. AGENT MESSAGE HELPERS
// ======================================================

function addChatMessage(
    content,
    role,
    extra = {}
) {

    const message = {

        id: uid(),

        role,

        content,

        createdAt:
            new Date().toISOString(),

        ...extra
    };

    state.messages.push(message);

    return message;
}

function messageContent(message) {

    return String(

        message.content

        ?? message.message

        ?? message.description

        ?? ""
    );
}

function messageStatus(message) {

    return String(

        message.status || ""

    ).toLowerCase();
}

function messageTime(message) {

    const value =

        message.createdAt

        || message.timestamp;

    if (!value) return "";

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "";
    }

    return date.toLocaleTimeString(

        "en-US",

        {
            hour: "numeric",
            minute: "2-digit"
        }
    );
}

function pendingApproval(message) {

    return message.approvalId != null

        && messageStatus(message)
            === "pending";
}

function actionResult(message) {

    return message.role !== "user"

        && [
            "success",
            "completed",
            "failed",
            "rejected"
        ].includes(
            messageStatus(message)
        );
}


// ======================================================
// 39. AGENT APPROVAL CARD
// ======================================================

function approvalCard(message) {

    const busy = approvalBusy.has(
        String(message.approvalId)
    );

    const actions =
        Array.isArray(message.actions)

            ? message.actions

            : [];

    return `

        <article class="approval-card">

            <h3>

                ▣ ${esc(
                    message.title
                    || "Action Proposal"
                )}

            </h3>

            <p>
                ${esc(messageContent(message))}
            </p>

            ${
                actions.map(action => `

                    <p>

                        • ${esc(

                            typeof action === "string"

                                ? action

                                : action.title
                                    || action.description
                                    || "Proposed action"
                        )}

                    </p>

                `).join("")
            }

            <div class="toolbar">

                <button
                    class="primary"

                    data-approval="${esc(message.approvalId)}"

                    data-decision="approve"

                    ${busy ? "disabled" : ""}
                >
                    ✓ Approve
                </button>

                <button
                    class="outline"

                    data-approval="${esc(message.approvalId)}"

                    data-decision="reject"

                    ${busy ? "disabled" : ""}
                >
                    × Reject
                </button>

            </div>

            <span class="message-time">
                ${esc(messageTime(message))}
            </span>

        </article>
    `;
}


// ======================================================
// 40. AGENT ACTION RESULT CARD
// ======================================================

function resultCard(message) {

    const status = messageStatus(message);

    const success = [

        "success",
        "completed"

    ].includes(status);

    const title =

        message.title

        || (

            success

                ? "Action Completed"

                : status === "rejected"

                    ? "Action Rejected"

                    : "Action Failed"
        );

    return `

        <article class="result-card

            ${status === "failed" ? "failed" : ""}

            ${status === "rejected" ? "rejected" : ""}

        ">

            <div class="panel-head">

                <h3>
                    ${esc(title)}
                </h3>

                <span class="category-tag ${
                    success ? "study" : "other"
                }">

                    ${
                        success

                            ? "✓ Completed"

                            : esc(status)
                    }

                </span>

            </div>

            <p>
                ${esc(messageContent(message))}
            </p>

            ${
                message.date

                    ? `
                        <p class="muted">
                            ▣ ${esc(message.date)}
                        </p>
                    `

                    : ""
            }

            ${
                message.start

                    ? `
                        <p class="muted">
                            ◷ ${esc(eventTime(message))}
                        </p>
                    `

                    : ""
            }

            <span class="message-time">
                ${esc(messageTime(message))}
            </span>

        </article>
    `;
}


// ======================================================
// 41. SHARED AGENT CHAT
// ======================================================

function renderChat() {

    const html = state.messages.map(message => {

        if (pendingApproval(message)) {

            return approvalCard(message);
        }

        if (actionResult(message)) {

            return resultCard(message);
        }

        return `

            <div class="message ${
                message.role === "user"

                    ? "user-message"

                    : "agent-message"
            }">

                ${esc(messageContent(message))}

                ${
                    messageStatus(message)
                        === "approved"

                        ? "<small>✓ Approved</small>"

                        : ""
                }

                <span class="message-time">
                    ${esc(messageTime(message))}
                </span>

            </div>
        `;

    }).join("")

    || `

        <div class="message agent-message">

            Welcome to StudySync!

            ${
                !DEMO && !CONFIG.agentAPI

                    ? "The Agent backend is not enabled."

                    : "Tell me what assignment you need to finish, or ask me to reorganize your schedule."
            }

        </div>
    `;

    for (const selector of [

        "#chat",

        "#fullChat"

    ]) {

        const chat = $(selector);

        if (!chat) continue;

        if (chat.innerHTML === html) {
            continue;
        }

        chat.innerHTML = html;

        chat.scrollTop = chat.scrollHeight;
    }

    renderAgentSidebar();
}


// ======================================================
// 42. DEMO AGENT PROPOSAL
// ======================================================

// No task or event is created before approval.

function createDemoProposal(command) {

    const scheduleRequest =

        /schedule|replan|reorganize|reschedule/i

            .test(command);

    if (scheduleRequest) {

        addChatMessage(

            "I can reorganize your unfinished study sessions around your existing events.",

            "agent",

            {
                title:
                    "Action Proposal: Reorganize Schedule",

                approvalId: uid(),

                status: "pending",

                actions: [

                    "Review unfinished study blocks",

                    "Find available study time",

                    "Update Timeline"
                ],

                proposal: {
                    type: "replan"
                }
            }
        );

        return;
    }

    const title = command

        .replace(
            /^(please\s+)?(add|create|finish|submit|plan)\s+/i,
            ""
        )

        .trim()

        .slice(0, 100);

    addChatMessage(

        "I can create an assignment and divide it into 30-minute study blocks.",

        "agent",

        {
            title:
                "Action Proposal: Create Assignment",

            approvalId: uid(),

            status: "pending",

            actions: [

                `Create task: ${title}`,

                `Suggested due date: ${dayOffset(3)}`,

                "Estimated effort: 2 hours",

                "Generate study microtasks"
            ],

            proposal: {

                type: "create-task",

                task: {

                    title,

                    due: dayOffset(3),

                    hours: 2,

                    priority: "Medium"
                }
            }
        }
    );
}


// ======================================================
// 43. SEND AGENT MESSAGE
// ======================================================

async function sendAgentMessage(form) {

    if (agentBusy)
        return;

    const input =
            form.querySelector("input");

    const content = input.value.trim();

    if (!content) {
        throw new Error(
                "Enter a message."
                );
    }

    requireFeature(
            CONFIG.agentAPI,
            "Agent"
            );

    agentBusy = true;

    if (!DEMO) {
        setText(
                "#agentConnectionStatus",
                "● Running ReAct Loop..."
                );
        setText(
                "#agentPanel .status",
                "● Running ReAct Loop..."
                );
    }

    try {

        if (DEMO) {

            addChatMessage(
                    content,
                    "user"
                    );

            createDemoProposal(content);

            saveState();

            renderChat();

        } else {

            await requestAPI(
                    API.chat,
                    "POST",
                    {
                        message: content
                    }
            );

            await loadAgentMessages();

            await refreshTasksAndCalendar();
        }

        input.value = "";

    } finally {

        agentBusy = false;

        if (!DEMO) {
            setText(
                    "#agentConnectionStatus",
                    "● Connected"
                    );
            setText(
                    "#agentPanel .status",
                    "● Connected"
                    );
        }
    }
}

// ======================================================
// 44. HUMAN APPROVAL
// ======================================================

async function decideApproval(
    id,
    decision
) {

    const key = String(id);

    if (
        approvalBusy.has(key)
    ) {
        return;
    }

    if (
        decision !== "approve"
        && decision !== "reject"
    ) {

        throw new Error(
            "Invalid approval decision."
        );
    }

    const message = state.messages.find(

        item =>

            String(item.approvalId) === key

            && pendingApproval(item)
    );

    if (!message) return;

    approvalBusy.add(key);

    renderChat();

    try {

        if (DEMO) {

            if (decision === "reject") {

                message.status = "rejected";

                addChatMessage(

                    "The proposed action was not executed.",

                    "agent",

                    {
                        title: "Action Rejected",

                        status: "rejected"
                    }
                );

            } else {

                const proposal =
                    message.proposal;

                if (
                    proposal?.type === "create-task"
                ) {

                    await createTask(
                        proposal.task
                    );

                    addChatMessage(

                        `Demo assignment "${proposal.task.title}" was created.`,

                        "agent",

                        {
                            title: "Assignment Created",

                            status: "success"
                        }
                    );

                } else if (
                    proposal?.type === "replan"
                ) {

                    const missed =
                        planSchedule();

                    addChatMessage(

                        missed

                            ? `Schedule updated. ${missed} blocks could not fit.`

                            : "Your demo study schedule was updated.",

                        "agent",

                        {
                            title: "Schedule Updated",

                            status: "success"
                        }
                    );

                } else {

                    throw new Error(
                        "Unsupported demo action."
                    );
                }

                message.status = "approved";
            }

            saveState();

        } else {

            requireFeature(

                CONFIG.agentAPI,

                "Agent approval"
            );

            await requestAPI(

                `${API.approval}/${encodeURIComponent(id)}`,

                "POST",

                {
                    decision
                }
            );

            // Backend determines the actual result.

            await loadAgentMessages();

            await refreshTasksAndCalendar();
        }

        renderAll();

    } catch (error) {

        fail(error);

    } finally {

        approvalBusy.delete(key);

        renderChat();
    }
}


// ======================================================
// 45. AGENT ACTION QUEUE
// ======================================================

function renderAgentSidebar() {

    const approvals =
        state.messages.filter(
            pendingApproval
        );

    const results =
        state.messages.filter(
            actionResult
        );

    const tasks = pendingTasks().flatMap(
        task => {

            const pending =
                task.microtasks.filter(
                    item => !isCompleted(item)
                );

            if (
                task.microtasks.length === 0
            ) {

                return [{

                    title: task.title,

                    date: task.due
                }];
            }

            return pending.map(
                microtask => ({

                    title:

                        `${task.title}: ${microtask.title}`,

                    date:

                        microtask.date

                        || task.due
                })
            );
        }
    );

    setText(

        "#pendingActions",

        `${approvals.length + tasks.length} pending`
    );

    const approvalHTML =
        approvals.map(approvalCard).join("");

    const tasksHTML = tasks.map(task => `

        <div class="queue-card">

            <strong>
                ☐ ${esc(task.title)}
            </strong>

            <small>

                ${
                    task.date

                        ? `Next: ${esc(task.date)}`

                        : "Not scheduled"
                }

            </small>

            <span class="category-tag study">

                Study

            </span>

        </div>

    `).join("");

    setHTML(

        "#actionQueue",

        approvalHTML + tasksHTML

        || empty("No pending actions.")
    );

    setHTML(

        "#recentResults",

        results.slice(-5)

            .reverse()

            .map(message => `

                <div class="queue-card">

                    <strong>

                        ${esc(
                            message.title
                            || "Action Result"
                        )}

                    </strong>

                    <small>

                        ${esc(
                            messageContent(message)
                        )}

                    </small>

                    <span class="category-tag">

                        ${esc(
                            messageStatus(message)
                        )}

                    </span>

                </div>

            `).join("")

        || empty("No action results yet.")
    );

    renderWeeklyStatistics();
}


// ======================================================
// 46. WEEKLY STATISTICS
// ======================================================

function renderWeeklyStatistics() {

    const start = new Date();

    const weekday =
        (start.getDay() + 6) % 7;

    start.setDate(
        start.getDate() - weekday
    );

    start.setHours(
        0, 0, 0, 0
    );

    const end = new Date(start);

    end.setDate(
        start.getDate() + 7
    );

    const events = state.events.filter(
        event =>

            event.date >= toISO(start)

            && event.date < toISO(end)
    );

    const completed = state.messages.filter(
        message => {

            if (

                ![
                    "success",
                    "completed"
                ].includes(
                    messageStatus(message)
                )
            ) {

                return false;
            }

            const date = new Date(

                message.updatedAt

                || message.createdAt

                || message.timestamp
            );

            return date >= start
                && date < end;
        }
    );

    setText(
        "#weekEvents",
        events.length
    );

    setText(
        "#completedActions",
        completed.length
    );

    setText(

        "#weekPending",

        state.messages.filter(
            pendingApproval
        ).length
    );
}


// ======================================================
// 47. AGENT API AND ASYNC REFRESH
// ======================================================

async function loadAgentMessages() {

    if (DEMO) return;

    requireFeature(
        CONFIG.agentAPI,
        "Agent"
    );

    const result =
        await requestAPI(API.chat);

    state.messages = extractArray(

        result,

        "messages"
    );

    setText(
        "#agentConnectionStatus",
        "● Connected"
    );

    renderChat();
}

async function syncAgentAndCalendar(
    manual = false
) {

    if (!user || agentPolling) {
        return;
    }

    if (DEMO) {

        if (manual) {

            renderAll();

            showToast("Demo updated.");
        }

        return;
    }

    if (
        tasksBusy
        || agentBusy
        || approvalBusy.size > 0
        || busyRequests > 0
    ) {
        return;
    }

    agentPolling = true;

    const epoch = generation;

    const operations = [];

    if (CONFIG.agentAPI) {

        operations.push(
            loadAgentMessages()
        );
    }

    if (CONFIG.calendarAPI) {

        operations.push(
            loadEvents()
        );
    }

    if (
        CONFIG.agentAPI
        || CONFIG.calendarAPI
    ) {

        operations.push(
            loadTasksFromDatabase()
        );
    }

    try {

        if (!operations.length) {

            if (manual) {

                showToast(

                    "Agent and Calendar APIs are not enabled.",

                    true
                );
            }

            return;
        }

        const results =
            await Promise.allSettled(
                operations
            );

        if (
            epoch !== generation
            || !user
        ) {
            return;
        }

        renderAll();

        if (
            currentView === "Timeline"
            && CONFIG.calendarAPI
        ) {

            await loadCalendar();
        }

        const rejected = results.find(
            result =>
                result.status === "rejected"
        );

        if (rejected) {

            if (manual) {

                fail(rejected.reason);
            }

        } else if (manual) {

            showToast(
                "Workspace updated."
            );
        }

    } finally {
        agentPolling = false;
    }
}

function bindAgent() {

    for (const selector of [
        "#agentForm",
        "#fullAgentForm"
    ]) {

        const form = $(selector);

        if (!form) continue;

        form.onsubmit = lockForm(

            form,

            () => sendAgentMessage(form)
        );
    }

    on(

        "#chat, #fullChat, #actionQueue",

        "click",

        event => {

            const button =
                event.target.closest(
                    "[data-approval]"
                );

            if (
                !button
                || button.disabled
            ) {
                return;
            }

            void decideApproval(

                button.dataset.approval,

                button.dataset.decision
            );
        }
    );

    on("#refreshAgent", "click", () => {

        void syncAgentAndCalendar(true);
    });
}


// ======================================================
// 48. SETTINGS
// ======================================================

function bindSettings() {

    on("#settingsBtn", "click", () => {

        $("#studyStart").value =
            state.settings.start;

        $("#studyEnd").value =
            state.settings.end;

        const dialog =
            $("#settingsDialog");

        if (!dialog.open) {
            dialog.showModal();
        }
    });

    on("#closeSettings", "click", () => {

        $("#settingsDialog")?.close();
    });

    on("#saveSettings", "click", async () => {

        const start = $("#studyStart").value;

        const end = $("#studyEnd").value;

        try {

            if (

                !validTime(start)

                || !validTime(end)

                || start >= end
            ) {

                throw new Error(
                    "End must be after start."
                );
            }

            if (!DEMO) {

                requireFeature(

                    CONFIG.settingsAPI,

                    "Planning settings"
                );

                await requestAPI(

                    API.settings,

                    "PUT",

                    {
                        start,
                        end
                    }
                );
            }

            state.settings = {
                start,
                end
            };

            if (DEMO) {

                const missed =
                    planSchedule();

                saveState();

                showToast(

                    missed

                        ? "Settings saved. Some blocks could not fit."

                        : "Settings saved."
                );

            } else {

                await refreshWorkspace();

                showToast(
                    "Settings saved."
                );
            }

            $("#settingsDialog").close();

            renderAll();

        } catch (error) {
            fail(error);
        }
    });
}


// ======================================================
// 49. FOCUS MODE
// ======================================================

function setFocusMode(focused) {

    document.body.classList.toggle(

        "focused",

        focused
    );

    [
        "#schedulePanel",
        "#dumpPanel",
        "#agentPanel"
    ].forEach(selector => {

        setHidden(
            selector,
            focused
        );
    });

    const dashboard =
        $(".dashboard");

    if (dashboard) {

        dashboard.style.gridTemplateColumns =

            focused ? "1fr" : "";

        dashboard.style.gridTemplateRows =

            focused ? "minmax(0, 1fr)" : "";
    }

    setText(

        "#focusMode",

        focused

            ? "● Exit Focus"

            : "● Focus Mode"
    );
}


// ======================================================
// 50. DARK MODE
// ======================================================

function bindAppearance() {

    const theme =
        readStorage(THEME_KEY);

    document.body.classList.toggle(

        "dark",

        theme === "dark"
    );

    on("#themeToggle", "click", () => {

        const dark =
            document.body.classList.toggle(
                "dark"
            );

        writeStorage(

            THEME_KEY,

            dark ? "dark" : "light"
        );
    });

    on("#focusMode", "click", () => {

        if (!user) return;

        if (currentView !== "Dashboard") {

            navigate("Dashboard");
        }

        const focused =

            !document.body.classList.contains(
                "focused"
            );

        setFocusMode(focused);
    });
}


// ======================================================
// 51. WORKSPACE REFRESH
// ======================================================

async function refreshWorkspace() {

    if (!user) return;

    if (DEMO) {

        renderAll();

        return;
    }

    const epoch = generation;

    const operations = [

        loadTasksFromDatabase()
    ];

    if (CONFIG.calendarAPI) {

        operations.push(
            loadEvents()
        );
    }

    if (CONFIG.settingsAPI) {

        operations.push(
            loadSettings()
        );
    }

    if (CONFIG.notesAPI) {

        operations.push(
            loadNotes()
        );
    }

    if (CONFIG.agentAPI) {

        operations.push(
            loadAgentMessages()
        );
    }

    const results =

        await Promise.allSettled(
            operations
        );

    if (
        epoch !== generation
        || !user
    ) {
        return;
    }

    results.forEach(result => {

        if (
            result.status === "rejected"
        ) {

            fail(result.reason);
        }
    });

    renderAll();
}


// ======================================================
// 52. UNSAVED NOTE PROTECTION
// ======================================================

window.addEventListener(

    "beforeunload",

    event => {

        if (!noteDirty || !user) {
            return;
        }

        event.preventDefault();

        event.returnValue = "";
    }
);


// ======================================================
// 53. APPLICATION INITIALIZATION
// ======================================================

async function initializeStudySync() {

    // Confirm the new HTML is available.

    const required = [

        "#auth",

        "#authForm",

        ".shell",

        ".dashboard",

        "#tasksPage",

        "#timelinePage",

        "#notesPage",

        "#agentPage",

        "#calendar",

        "#noteEditor",

        "#fullChat"
    ];

    const missing = required.filter(

        selector => !$(selector)
    );

    if (missing.length) {

        console.error(

            "StudySync HTML/JS mismatch:",

            missing
        );

        showToast(

            "HTML and JavaScript versions do not match. Check the browser console.",

            true
        );

        return;
    }

    // Bind all UI modules.

    bindAppearance();

    bindAuthentication();

    bindProfile();

    bindNavigation();

    bindDashTabs();

    bindTimer();

    bindTaskManagement();

    bindCalendar();

    bindBrainDump();

    bindAgent();

    bindSettings();

    updateTimer();

    setHidden(".shell", true);

    setHidden("#auth", false);

    showAuthView("login");

    // Password reset email link.

    if (resetToken) {

        showAuthView("reset");

        return;
    }

    // Demo mode requires no backend session.

    if (DEMO) {

        setText(

            "#authStatus",

            "Demo Mode · Browser-only data. Do not enter real credentials."
        );

        setText(

            ".footnote",

            "StudySync · Local Demo"
        );

        setText(

            "#agentPanel .status",

            "● Demo Copilot"
        );

        console.log(
            "StudySync demo initialized."
        );

        return;
    }

    // Verify a real backend session.

    try {

        const session =
            await checkSession();

        if (

            session.authenticated === true

            || (
                session.user

                && session.authenticated !== false
            )
        ) {

            enter(

                session.user

                || {
                    username: "Student"
                }
            );

            await refreshWorkspace();

        } else {

            setText(

                "#authStatus",

                "Sign in to continue."
            );
        }

    } catch (error) {

        setText(

            "#authStatus",

            error.status === 401

                ? "Sign in to continue."

                : `Server connection: ${error.message}`
        );
    }

    console.log(

        "StudySync initialized."
    );
}


// ======================================================
// 54. BACKGROUND UI SYNCHRONIZATION
// ======================================================

setInterval(() => {

    if (

        user

        && !document.hidden

        && [

            "Dashboard",

            "Timeline",

            "Agent"

        ].includes(currentView)
    ) {

        void syncAgentAndCalendar();
    }

}, CONFIG.pollInterval);


// ======================================================
// 55. START APPLICATION
// ======================================================

if (document.readyState === "loading") {

    document.addEventListener(

        "DOMContentLoaded",

        initializeStudySync,

        {
            once: true
        }
    );

} else {

    void initializeStudySync();
}

// ======================================================
// END OF STUDYSYNC SCRIPT
// ======================================================
