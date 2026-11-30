// ===== 用户 / 群组 / 部门折叠状态与本地持久化 =====
/**
 * 切换用户 / 群组分组的折叠状态，并持久化到 localStorage。
 */
function toggleSection(section) {
    const list = $(section + 'List');
    const toggle = $(section + 'Toggle');
    if (!list || !toggle) {
        return;
    }
    const collapsed = !list.classList.contains('hidden');
    list.classList.toggle('hidden', collapsed);
    const search = $(section + 'Search');
    if (search) {
        search.classList.toggle('hidden', collapsed);
    }
    toggle.classList.toggle('collapsed', collapsed);
    try {
        localStorage.setItem('im.section.' + section, collapsed ? '1' : '0');
    } catch (e) {
        // 隐私模式下 localStorage 可能不可用
    }
}

function applySectionState() {
    ['user', 'group', 'message'].forEach(section => {
        let collapsed = false;
        try {
            collapsed = localStorage.getItem('im.section.' + section) === '1';
        } catch (e) {
            collapsed = false;
        }
        const list = $(section + 'List');
        const toggle = $(section + 'Toggle');
        if (!list || !toggle) {
            return;
        }
        list.classList.toggle('hidden', collapsed);
        const search = $(section + 'Search');
        if (search) {
            search.classList.toggle('hidden', collapsed);
        }
        toggle.classList.toggle('collapsed', collapsed);
    });
}

function loadDepartmentState() {
    collapsedDepartments = new Set();
    try {
        const raw = localStorage.getItem('im.departments');
        if (raw) {
            JSON.parse(raw).forEach(name => collapsedDepartments.add(name));
        }
    } catch (e) {
        collapsedDepartments = new Set();
    }
}

/**
 * 切换某个部门的折叠状态并写入 localStorage。
 */
function toggleDepartment(index) {
    const department = departmentKeys[index];
    if (!department) {
        return;
    }
    if (collapsedDepartments.has(department)) {
        collapsedDepartments.delete(department);
    } else {
        collapsedDepartments.add(department);
    }
    try {
        localStorage.setItem('im.departments', JSON.stringify(Array.from(collapsedDepartments)));
    } catch (e) {
        // 隐私模式下 localStorage 可能不可用
    }
    renderUsers();
}