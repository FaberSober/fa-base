package com.faber.api.base.rbac.biz;

import cn.hutool.core.collection.ListUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
//import com.alicp.jetcache.anno.Cached;
import com.faber.api.base.rbac.entity.RbacMenu;
import com.faber.api.base.rbac.entity.RbacRole;
import com.faber.api.base.rbac.entity.RbacRoleMenu;
import com.faber.api.base.rbac.entity.RbacUserRole;
import com.faber.api.base.rbac.enums.RbacMenuLevelEnum;
import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.api.base.rbac.mapper.RbacUserRoleMapper;
import com.faber.api.base.rbac.vo.RbacUserRoleRetVo;
import com.faber.api.base.rbac.vo.req.RbacUserRoleQueryVo;
import com.faber.api.base.rbac.vo.req.RbacUserRoleUpdateVo;
import com.faber.api.base.rbac.vo.req.RbacUserRolesVo;
import com.faber.api.base.tn.biz.TenantPermissionBiz;
import com.faber.api.base.tn.biz.TenantUserBiz;
import com.faber.core.config.redis.annotation.FaCacheClear;
import com.faber.core.constant.CommonConstants;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.exception.BuzzException;
import com.faber.core.exception.NoDataException;
import com.faber.core.vo.msg.TableRet;
import com.faber.core.vo.query.BasePageQuery;
import com.faber.core.vo.tree.TreeNode;
import com.faber.core.web.biz.BaseBiz;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * BASE-用户角色关联表
 *
 * @author Farando
 * @email faberxu@gmail.com
 * @date 2022-09-19 11:40:40
 */
@Service
public class RbacUserRoleBiz extends BaseBiz<RbacUserRoleMapper, RbacUserRole> {

    private static final String PERMISSION_CACHE_NAME = "RbacUserRoleBiz.permission";

    @Autowired
    private RbacRoleBiz rbacRoleBiz;

    @Autowired
    private RbacRoleMenuBiz rbacRoleMenuBiz;

    @Autowired
    private RbacMenuBiz rbacMenuBiz;

    @Lazy
    @Autowired
    private TenantPermissionBiz tenantPermissionBiz;

    @Lazy
    @Autowired
    private TenantUserBiz tenantUserBiz;

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean save(RbacUserRole entity) {
        checkCanAssignBinding(entity == null ? null : entity.getUserId(), entity == null ? null : entity.getRoleId());
        return super.save(entity);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean saveBatch(Collection<RbacUserRole> entityList) {
        if (entityList == null || entityList.isEmpty()) {
            return true;
        }
        entityList.forEach(entity -> checkCanAssignBinding(entity.getUserId(), entity.getRoleId()));
        return super.saveBatch(entityList);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean saveBatch(Collection<RbacUserRole> entityList, int batchSize) {
        if (entityList == null || entityList.isEmpty()) {
            return true;
        }
        entityList.forEach(entity -> checkCanAssignBinding(entity.getUserId(), entity.getRoleId()));
        return super.saveBatch(entityList, batchSize);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean saveOrUpdate(RbacUserRole entity) {
        return entity.getId() == null ? save(entity) : updateById(entity);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean saveOrUpdateBatch(Collection<RbacUserRole> entityList) {
        if (entityList == null || entityList.isEmpty()) {
            return true;
        }
        for (RbacUserRole entity : entityList) {
            if (!saveOrUpdate(entity)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean saveOrUpdateBatch(Collection<RbacUserRole> entityList, int batchSize) {
        return saveOrUpdateBatch(entityList);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean updateById(RbacUserRole entity) {
        RbacUserRole existing = getExisting(entity.getId());
        checkCanManageBinding(existing);
        if (!Objects.equals(existing.getUserId(), entity.getUserId())
                || !Objects.equals(existing.getRoleId(), entity.getRoleId())) {
            throw new BuzzException("用户角色关联的用户和角色不可修改");
        }
        return super.updateById(entity);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean updateBatchById(Collection<RbacUserRole> entityList) {
        if (entityList == null || entityList.isEmpty()) {
            return true;
        }
        for (RbacUserRole entity : entityList) {
            if (!updateById(entity)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean updateBatchById(Collection<RbacUserRole> entityList, int batchSize) {
        return updateBatchById(entityList);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public boolean removeById(Serializable id) {
        RbacUserRole userRole = getExisting(id);
        checkCanManageBinding(userRole);
        return super.removeById(id);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public void removeBatchByIds(List<Serializable> ids) {
        ids.forEach(id -> checkCanManageBinding(getExisting(id)));
        super.removeBatchByIds(ids);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public void removePerById(Serializable id) {
        checkCanManageBinding(getExisting(id));
        super.removePerById(id);
    }

    @FaCacheClear(pre = "rbac:")
    @Override
    public void removePerByIds(Collection<? extends Serializable> ids) {
        ids.forEach(id -> checkCanManageBinding(getExisting(id)));
        super.removePerByIds(ids);
    }

    @Override
    public void removeByQuery(com.faber.core.vo.query.QueryParams query) {
        if (isTenantEnabled()) {
            throw new BuzzException("多租户模式不支持按条件删除用户角色");
        }
        super.removeByQuery(query);
    }

    @Override
    public void removeMine() {
        if (isTenantEnabled()) {
            throw new BuzzException("多租户模式不支持按条件删除用户角色");
        }
        super.removeMine();
    }

    public List<Long> getUserRoleIds(String userId) {
        List<RbacUserRole> userRoleList = lambdaQuery().eq(RbacUserRole::getUserId, userId).list();
        return userRoleList.stream().map(RbacUserRole::getRoleId).collect(Collectors.toList());
    }

    /**
     * 初始化用户与租户管理员角色的绑定关系。
     */
    @FaCacheClear(pre = "rbac:")
    public void ensureUserRole(String userId, Long roleId) {
        clearPermissionCache();
        if (StrUtil.isBlank(userId) || roleId == null) {
            return;
        }
        Long count = baseMapper.selectCount(new QueryWrapper<RbacUserRole>()
                .eq("user_id", userId)
                .eq("role_id", roleId));
        if (count != null && count > 0) {
            return;
        }

        RbacUserRole userRole = new RbacUserRole();
        userRole.setUserId(userId);
        userRole.setRoleId(roleId);
        super.save(userRole);
    }

    public List<RbacRole> getUserRoles(String userId) {
        String cacheKey = permissionCacheKey("roles", userId, "");
        Map<Serializable, Object> cache = permissionCache();
        if (cache.containsKey(cacheKey)) {
            return (List<RbacRole>) cache.get(cacheKey);
        }

        List<Long> roleIds = this.getUserRoleIds(userId);
        if (roleIds.isEmpty()) {
            List<RbacRole> roles = new ArrayList<>();
            cache.put(cacheKey, roles);
            return roles;
        }

        List<RbacRole> roles = rbacRoleBiz.listVisibleRolesByIds(roleIds);
        cache.put(cacheKey, roles);
        return roles;
    }

    public List<RbacMenu> getUserMenus(String userId, RbacMenuScopeEnum scope) {
        String cacheKey = permissionCacheKey("menus", userId, scope == null ? "" : scope.getValue());
        Map<Serializable, Object> cache = permissionCache();
        if (cache.containsKey(cacheKey)) {
            return (List<RbacMenu>) cache.get(cacheKey);
        }

        List<Long> roleIds = this.getUserRoles(userId).stream().map(RbacRole::getId).collect(Collectors.toList());
        if (roleIds.isEmpty()) {
            List<RbacMenu> menus = new ArrayList<>();
            cache.put(cacheKey, menus);
            return menus;
        }

        List<RbacRoleMenu> roleMenuList = rbacRoleMenuBiz.lambdaQuery()
                .in(RbacRoleMenu::getRoleId, roleIds)
                .list();
        List<Long> menuIds = roleMenuList.stream().map(RbacRoleMenu::getMenuId).collect(Collectors.toList());
        if (menuIds.isEmpty()) {
            List<RbacMenu> menus = new ArrayList<>();
            cache.put(cacheKey, menus);
            return menus;
        }
        menuIds = limitToTenantPermissions(userId, menuIds);
        if (menuIds.isEmpty()) {
            List<RbacMenu> menus = new ArrayList<>();
            cache.put(cacheKey, menus);
            return menus;
        }

        List<RbacMenu> menus = rbacMenuBiz.lambdaQuery()
                .eq(RbacMenu::getStatus, true)
                .eq(RbacMenu::getScope, scope)
                .in(RbacMenu::getId, menuIds)
                .orderByAsc(RbacMenu::getSort)
                .orderByAsc(RbacMenu::getId)
                .list();
        cache.put(cacheKey, menus);
        return menus;
    }

    public List<TreeNode<RbacMenu>> getUserMenusTree(String userId, RbacMenuScopeEnum scope) {
        String cacheKey = permissionCacheKey("menu-tree", userId, scope == null ? "" : scope.getValue());
        Map<Serializable, Object> cache = permissionCache();
        if (cache.containsKey(cacheKey)) {
            return (List<TreeNode<RbacMenu>>) cache.get(cacheKey);
        }

        List<RbacMenu> list = this.getUserMenus(userId, scope);
        List<TreeNode<RbacMenu>> tree = rbacMenuBiz.listToTree(includeNavigationAncestors(list, scope), CommonConstants.ROOT);
        cache.put(cacheKey, tree);
        return tree;
    }

    /**
     * 菜单树需要包含已授权菜单的父级结构节点；这些节点只用于导航树组装，
     * 不会加入 getUserMenus 返回的实际授权菜单集合。
     */
    private List<RbacMenu> includeNavigationAncestors(List<RbacMenu> menus, RbacMenuScopeEnum scope) {
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }

        List<RbacMenu> availableMenus = rbacMenuBiz.listNavigationMenus(scope);
        Map<Long, RbacMenu> menuById = availableMenus.stream()
                .filter(menu -> menu.getId() != null)
                .collect(Collectors.toMap(RbacMenu::getId, menu -> menu, (existing, ignored) -> existing,
                        LinkedHashMap::new));
        // 缓存只补充导航祖先，已授权菜单以本次查询结果为准。
        for (RbacMenu menu : menus) {
            if (menu != null && menu.getId() != null) menuById.put(menu.getId(), menu);
        }

        Set<Long> treeMenuIds = new LinkedHashSet<>();
        Set<Long> visitedParents = new LinkedHashSet<>();
        for (RbacMenu menu : menus) {
            if (menu == null || menu.getId() == null) {
                continue;
            }
            treeMenuIds.add(menu.getId());
            if (menu.getLevel() != RbacMenuLevelEnum.MENU) {
                continue;
            }

            Long parentId = menu.getParentId();
            while (parentId != null && !Objects.equals(parentId, (long) CommonConstants.ROOT)) {
                RbacMenu parent = menuById.get(parentId);
                if (parent == null) {
                    break;
                }
                if (!visitedParents.add(parentId)) break;
                treeMenuIds.add(parent.getId());
                parentId = parent.getParentId();
            }
        }

        return menuById.values().stream()
                .filter(menu -> treeMenuIds.contains(menu.getId()))
                .toList();
    }

    private List<Long> limitToTenantPermissions(String userId, List<Long> menuIds) {
        if (!isTenantEnabled() || isSuperAdminUser(userId)) {
            return menuIds;
        }
        String tenantId = getCurrentTenantId();
        if (StrUtil.isBlank(tenantId)) {
            return List.of();
        }
        Set<Long> allowedMenuIds = new HashSet<>(tenantPermissionBiz.getAllowedMenuIds(tenantId));
        return menuIds.stream().filter(allowedMenuIds::contains).distinct().toList();
    }

    /**
     * 校验用户是否有该权限点{@link RbacMenu#getLinkUrl()}
     * @param userId
     * @param linkUrl
     * @return
     */
    public boolean checkUserLinkUrl(String userId, String linkUrl) {
        String cacheKey = permissionCacheKey("link", userId, linkUrl);
        Map<Serializable, Object> cache = permissionCache();
        if (cache.containsKey(cacheKey)) {
            return (Boolean) cache.get(cacheKey);
        }

        String tenantId = null;
        if (isTenantEnabled() && !isSuperAdminUser(userId)) {
            tenantId = getCurrentTenantId();
            if (StrUtil.isBlank(tenantId)) {
                cache.put(cacheKey, false);
                return false;
            }
        }
        boolean granted = baseMapper.countByUserIdAndLinkUrl(userId, linkUrl, tenantId) > 0;
        cache.put(cacheKey, granted);
        return granted;
    }

    public TableRet<RbacUserRoleRetVo> pageVo(BasePageQuery<RbacUserRoleQueryVo> query) {
        if (query.getQuery() != null && query.getQuery().getRoleId() != null) {
            rbacRoleBiz.checkCanViewRole(query.getQuery().getRoleId());
        }
        PageInfo<RbacUserRoleRetVo> info = PageHelper.startPage(query.getCurrent(), query.getPageSize())
                .doSelectPageInfo(() -> baseMapper.pageVo(query.getQuery(), query.getSorter()));
        return new TableRet<>(info);
    }

    public void changeUserRoles(String userId, Long roleId) {
        this.changeUserRoles(userId, ListUtil.toList(roleId));
    }

    /**
     * 修改用户角色关联
     * @param userId
     * @param roleIds
     */
    public void changeUserRoles(String userId, List<Long> roleIds) {
        clearPermissionCache();
        if (StrUtil.isEmpty(userId)) {
            throw new BuzzException("用户ID不能为空");
        }
        if (roleIds == null || roleIds.isEmpty()) {
            throw new BuzzException("更新需要指定角色ID");
        }

        List<RbacUserRole> existingBindings = baseMapper.selectList(new QueryWrapper<RbacUserRole>()
                .eq("user_id", userId));
        Map<Long, RbacRole> existingRoles = loadRoles(existingBindings.stream()
                .map(RbacUserRole::getRoleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        Set<Long> existingRoleIds = existingRoles.keySet();
        Set<Long> requestedRoleIds = new LinkedHashSet<>();
        for (Long roleId : roleIds) {
            if (roleId == null) {
                throw new BuzzException("角色ID不能为空");
            }
            requestedRoleIds.add(roleId);
        }

        Map<Long, RbacRole> requestedRoles = loadRoles(requestedRoleIds);
        for (Long roleId : requestedRoleIds) {
            RbacRole role = requestedRoles.get(roleId);
            checkRoleBindingScope(role);
            checkUserTenant(userId, role);
            if (!isPreservedRole(existingRoleIds, role)) {
                rbacRoleBiz.checkCanAssignRole(role);
            }
        }

        for (RbacUserRole binding : existingBindings) {
            RbacRole role = existingRoles.get(binding.getRoleId());
            if (isManagedBinding(role) && !requestedRoleIds.contains(binding.getRoleId())) {
                super.removeById(binding.getId());
            }
        }

        for (Long roleId : requestedRoleIds) {
            if (existingRoleIds.contains(roleId)) {
                continue;
            }
            RbacUserRole userRole = new RbacUserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(roleId);
            super.save(userRole);
        }
        clearPermissionCache();
    }

    public void addUsers(RbacUserRoleUpdateVo param) {
        clearPermissionCache();
        if (param == null || param.getRoleId() == null || param.getUserIds() == null || param.getUserIds().isEmpty()) {
            throw new BuzzException("用户和角色不能为空");
        }
        Long roleId = param.getRoleId();
        RbacRole role = rbacRoleBiz.getRoleForBinding(roleId);
        checkRoleBindingScope(role);
        rbacRoleBiz.checkCanAssignRole(role);
        for (String userId : param.getUserIds()) {
            checkUserTenant(userId, role);
            long count = lambdaQuery()
                    .eq(RbacUserRole::getUserId, userId)
                    .eq(RbacUserRole::getRoleId, roleId)
                    .count();
            if (count == 1) continue;

            if (count > 0) {
                lambdaUpdate()
                        .eq(RbacUserRole::getUserId, userId)
                        .eq(RbacUserRole::getRoleId, roleId)
                        .remove();
            }

            RbacUserRole userRole = new RbacUserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(roleId);
            super.save(userRole);
        }
        clearPermissionCache();
    }

    @Transactional
    @FaCacheClear(pre = "rbac:")
    public void updateUserRoles(RbacUserRolesVo params) {
        if (params == null) {
            throw new BuzzException("用户角色参数不能为空");
        }
        changeUserRoles(params.getUserId(), params.getRoleIds());
    }

    private void checkCanAssignBinding(String userId, Long roleId) {
        if (StrUtil.isBlank(userId) || roleId == null) {
            throw new BuzzException("用户和角色不能为空");
        }
        RbacRole role = rbacRoleBiz.getRoleForBinding(roleId);
        checkRoleBindingScope(role);
        rbacRoleBiz.checkCanAssignRole(role);
        checkUserTenant(userId, role);
    }

    private Map<Serializable, Object> permissionCache() {
        return BaseContextHandler.getCacheMap(PERMISSION_CACHE_NAME);
    }

    private void clearPermissionCache() {
        permissionCache().clear();
    }

    String permissionCacheKey(String type, String userId, Object target) {
        String tenantId = isTenantEnabled() ? getCurrentTenantId() : null;
        return String.join("\u0000", cacheKeyPart(type), cacheKeyPart(userId), cacheKeyPart(tenantId), cacheKeyPart(target));
    }

    private String cacheKeyPart(Object value) {
        return value == null ? "" : value.toString();
    }

    private void checkCanManageBinding(RbacUserRole userRole) {
        if (userRole == null) {
            throw new NoDataException();
        }
        if (Objects.equals(userRole.getRoleId(), 1L)) {
            throw new BuzzException("不能删除默认的超级管理员角色");
        }
        RbacRole role = rbacRoleBiz.getRoleForBinding(userRole.getRoleId());
        checkRoleBindingScope(role);
        rbacRoleBiz.checkCanManageRole(role);
    }

    private void checkRoleBindingScope(RbacRole role) {
        if (isTenantEnabled() && !rbacRoleBiz.isRoleInTenantScope(role, getCurrentTenantId())) {
            throw new BuzzException("角色不属于当前租户范围");
        }
    }

    private void checkUserTenant(String userId, RbacRole role) {
        String tenantId = getCurrentTenantId();
        if (isTenantEnabled() && rbacRoleBiz.isTenantRole(role) && StrUtil.isNotBlank(tenantId)
                && !tenantUserBiz.hasUserTenant(userId, tenantId)) {
            throw new BuzzException("用户未加入当前租户");
        }
    }

    private boolean isPreservedRole(Set<Long> existingRoleIds, RbacRole role) {
        return !isSuperAdminUser(getCurrentUserId())
                && existingRoleIds.contains(role.getId())
                && (!rbacRoleBiz.isTenantRole(role) || rbacRoleBiz.isTenantAdminRole(role));
    }

    private boolean isManagedBinding(RbacRole role) {
        if (!isTenantEnabled()) {
            return true;
        }
        return rbacRoleBiz.isRoleInTenantScope(role, getCurrentTenantId())
                && (isSuperAdminUser(getCurrentUserId())
                || (rbacRoleBiz.isTenantRole(role) && !rbacRoleBiz.isTenantAdminRole(role)));
    }

    private Map<Long, RbacRole> loadRoles(Collection<Long> roleIds) {
        return roleIds.stream()
                .map(rbacRoleBiz::getRoleForBinding)
                .collect(Collectors.toMap(RbacRole::getId, role -> role));
    }

    private RbacUserRole getExisting(Serializable id) {
        RbacUserRole userRole = baseMapper.selectByIdIgnoreLogic(id);
        if (userRole == null || Boolean.TRUE.equals(userRole.getDeleted())) {
            throw new NoDataException();
        }
        return userRole;
    }

}
