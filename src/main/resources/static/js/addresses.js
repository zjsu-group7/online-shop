/* ============================================================
   买家端 · 收货地址：列表 / 新增 / 修改 / 删除 / 设默认
   对应接口（v5 · 11.4）：
     GET    /api/customer/addresses            → { items: AddressView[] }
     POST   /api/customer/addresses            → AddressView
     PUT    /api/customer/addresses/{id}       → AddressView
     DELETE /api/customer/addresses/{id}       → null
     PUT    /api/customer/addresses/{id}/default → AddressView
   单品小铺 · 迭代 5（挑战需求 C）· 邱圣洁
   ============================================================ */
(function () {
  'use strict';

  var App = window.App;
  var Api = window.Api;
  var $ = function (id) { return document.getElementById(id); };

  var addresses = [];
  var editingId = null;

  var els = {
    loading: $('addr-loading'),
    empty: $('addr-empty'),
    body: $('addr-body'),
    list: $('addr-list'),
    count: $('addr-count'),
    newBtn: $('addr-new'),
    modal: $('addr-modal'),
    modalTitle: $('addr-modal-title'),
    modalSub: $('addr-modal-sub'),
    form: $('addr-form'),
    recipient: $('addr-recipient'),
    phone: $('addr-phone'),
    province: $('addr-province'),
    city: $('addr-city'),
    district: $('addr-district'),
    detail: $('addr-detail'),
    isDefault: $('addr-default'),
    save: $('addr-save'),
    cancel: $('addr-cancel'),
    errors: {
      recipient: $('addr-recipient-error'),
      phone: $('addr-phone-error'),
      province: $('addr-province-error'),
      city: $('addr-city-error'),
      district: $('addr-district-error'),
      detail: $('addr-detail-error')
    }
  };

  /* ==================== 加载与渲染 ==================== */

  async function load() {
    App.show(els.loading, true);
    App.show(els.body, false);
    App.show(els.empty, false);
    try {
      var data = await Api.listAddresses();
      addresses = (data && data.items) || [];
      render();
    } catch (e) {
      if (Api.isAuthError(e)) { toLogin(); return; }
      App.showToast(e.message || '地址加载失败', 'error');
      App.show(els.empty, true);
    } finally {
      App.show(els.loading, false);
    }
  }

  function fullAddress(a) {
    return [a.province, a.city, a.district, a.detail].filter(Boolean).join(' ');
  }

  function render() {
    els.count.textContent = addresses.length ? ('共 ' + addresses.length + ' 条') : '';
    App.show(els.empty, addresses.length === 0);
    App.show(els.body, addresses.length > 0);
    if (!addresses.length) { els.list.innerHTML = ''; return; }

    var html = '';
    addresses.forEach(function (a) {
      html += '<div class="addr-card' + (a.isDefault ? ' is-default' : '') + '">'
        + '<div class="addr-head">'
          + '<b>' + App.escapeHtml(a.recipientName || '-') + '</b>'
          + '<span style="color:var(--text-secondary)">' + App.escapeHtml(a.phone || '') + '</span>'
          + (a.isDefault ? '<span class="badge badge-traded">默认</span>' : '')
        + '</div>'
        + '<p class="addr-detail">' + App.escapeHtml(fullAddress(a)) + '</p>'
        + '<div class="addr-actions">'
          + '<button type="button" class="btn btn-ghost btn-xs" data-edit="' + App.escapeHtml(a.id) + '">编辑</button>'
          + (a.isDefault ? '' : '<button type="button" class="btn btn-ghost btn-xs" data-default="' + App.escapeHtml(a.id) + '">设为默认</button>')
          + '<button type="button" class="btn btn-ghost-danger btn-xs" data-del="' + App.escapeHtml(a.id) + '">删除</button>'
        + '</div>'
      + '</div>';
    });
    els.list.innerHTML = html;
  }

  /* ==================== 弹窗表单 ==================== */

  function clearErrors() {
    Object.keys(els.errors).forEach(function (k) { App.fieldError(els.errors[k], ''); });
  }

  function openModal(address) {
    clearErrors();
    editingId = address ? address.id : null;
    els.modalTitle.textContent = address ? '编辑收货地址' : '新增收货地址';
    els.modalSub.textContent = address ? ('地址 ID：' + address.id) : '带 * 为必填项';
    els.recipient.value = address ? (address.recipientName || '') : '';
    els.phone.value = address ? (address.phone || '') : '';
    els.province.value = address ? (address.province || '') : '';
    els.city.value = address ? (address.city || '') : '';
    els.district.value = address ? (address.district || '') : '';
    els.detail.value = address ? (address.detail || '') : '';
    els.isDefault.checked = address ? !!address.isDefault : addresses.length === 0;
    els.modal.hidden = false;
    els.recipient.focus();
  }

  function closeModal() {
    els.modal.hidden = true;
    editingId = null;
  }

  function validate() {
    var ok = true;
    var checks = [
      ['recipient', els.recipient.value, '请输入收货人姓名'],
      ['phone', els.phone.value, '请输入联系电话'],
      ['province', els.province.value, '请输入省份'],
      ['city', els.city.value, '请输入城市'],
      ['district', els.district.value, '请输入区 / 县'],
      ['detail', els.detail.value, '请输入详细地址']
    ];
    checks.forEach(function (c) {
      var value = String(c[1] || '').trim();
      if (!value) { App.fieldError(els.errors[c[0]], c[2]); ok = false; }
      else App.fieldError(els.errors[c[0]], '');
    });
    if (!ok) return false;

    if (!/^1\d{10}$/.test(els.phone.value.trim()) && !/^0\d{2,3}-?\d{7,8}$/.test(els.phone.value.trim())) {
      App.fieldError(els.errors.phone, '请输入有效的手机号或座机号');
      return false;
    }
    return true;
  }

  els.newBtn.addEventListener('click', function () { openModal(null); });
  els.cancel.addEventListener('click', closeModal);

  els.form.addEventListener('submit', async function (e) {
    e.preventDefault();
    if (!validate()) return;

    var body = {
      recipientName: els.recipient.value.trim(),
      phone: els.phone.value.trim(),
      province: els.province.value.trim(),
      city: els.city.value.trim(),
      district: els.district.value.trim(),
      detail: els.detail.value.trim(),
      isDefault: !!els.isDefault.checked
    };

    App.setLoading(els.save, true, '保存中');
    try {
      if (editingId) await Api.updateAddress(editingId, body);
      else await Api.createAddress(body);
      App.showToast(editingId ? '地址已更新' : '地址已新增', 'success');
      closeModal();
      load();
    } catch (err) {
      if (Api.isAuthError(err)) { toLogin(); return; }
      App.showToast(err.message || '保存失败', 'error');
    } finally {
      App.setLoading(els.save, false);
    }
  });

  /* ==================== 卡片操作 ==================== */

  function findAddress(id) {
    return addresses.filter(function (a) { return String(a.id) === String(id); })[0] || null;
  }

  els.list.addEventListener('click', async function (e) {
    var editBtn = e.target.closest ? e.target.closest('[data-edit]') : null;
    var defBtn = e.target.closest ? e.target.closest('[data-default]') : null;
    var delBtn = e.target.closest ? e.target.closest('[data-del]') : null;

    if (editBtn) {
      var a = findAddress(editBtn.getAttribute('data-edit'));
      if (a) openModal(a);
      return;
    }

    if (defBtn) {
      App.setLoading(defBtn, true);
      try {
        await Api.setDefaultAddress(defBtn.getAttribute('data-default'));
        App.showToast('已设为默认地址', 'success');
        load();
      } catch (err) {
        if (Api.isAuthError(err)) { toLogin(); return; }
        App.showToast(err.message || '设置失败', 'error');
      } finally {
        App.setLoading(defBtn, false);
      }
      return;
    }

    if (delBtn) {
      var target = findAddress(delBtn.getAttribute('data-del'));
      if (!confirm('确定删除该收货地址吗？删除后不可恢复。' + (target && target.isDefault ? '\n这是你的默认地址，删除后将没有默认地址。' : ''))) return;
      App.setLoading(delBtn, true);
      try {
        await Api.deleteAddress(delBtn.getAttribute('data-del'));
        App.showToast('地址已删除', 'success');
        load();
      } catch (err) {
        if (Api.isAuthError(err)) { toLogin(); return; }
        App.showToast(err.message || '删除失败', 'error');
      } finally {
        App.setLoading(delBtn, false);
      }
    }
  });

  /* ==================== 工具 ==================== */

  function toLogin() {
    Api.setCustomerSession(null);
    App.showToast('请先登录', 'error');
    setTimeout(function () {
      location.href = 'login.html?redirect=' + encodeURIComponent('addresses.html');
    }, 800);
  }

  /* ==================== 启动 ==================== */

  App.renderCustomerNav();
  if (App.requireCustomerLogin('addresses.html')) load();
})();
