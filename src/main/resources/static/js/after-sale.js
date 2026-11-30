/* ============================================================
   买家端 · 售后服务：发起 / 列表 / 详情 / 撤销
   对应接口（v5 · 11.6）：
     POST /api/customer/after-sales                 { orderItemId, type, title, description, images?[] }
     GET  /api/customer/after-sales                 → { items: AfterSaleView[] }
     GET  /api/customer/after-sales/{id}            → AfterSaleView
     POST /api/customer/after-sales/{id}/cancel     → AfterSaleView（仅 PENDING）
   枚举：type/result = REFUND / RETURN / EXCHANGE；status = PENDING / RESOLVED / CANCELLED
   单品小铺 · 迭代 5（挑战需求 C）· 邱圣洁
   ============================================================ */
(function () {
  'use strict';

  var App = window.App;
  var Api = window.Api;
  var $ = function (id) { return document.getElementById(id); };

  var MAX_IMAGES = 5;
  var orders = [];          /* 本人订单（含 items） */
  var itemsByOrder = {};    /* orderNo -> OrderItemView[] */
  var images = [];          /* 已选图片 Base64 */
  var afterSales = [];

  var els = {
    form: $('as-form'),
    orderSelect: $('as-order'),
    itemSelect: $('as-item'),
    type: $('as-type'),
    title: $('as-title'),
    desc: $('as-desc'),
    submit: $('as-submit'),
    formHint: $('as-form-hint'),
    imagePick: $('as-images-pick'),
    imageInput: $('as-images-input'),
    imageCount: $('as-images-count'),
    imagePreview: $('as-images-preview'),
    listLoading: $('as-list-loading'),
    listEmpty: $('as-list-empty'),
    listBody: $('as-list-body'),
    list: $('as-list'),
    count: $('as-count'),
    detailModal: $('as-detail-modal'),
    detailBody: $('as-detail-body'),
    detailClose: $('as-detail-close'),
    errors: {
      order: $('as-order-error'),
      item: $('as-item-error'),
      title: $('as-title-error'),
      desc: $('as-desc-error')
    }
  };

  /* ==================== 订单与商品下拉 ==================== */

  async function loadOrders() {
    try {
      var data = await Api.listMyOrders(1, 50);
      orders = (data && data.items) || [];
    } catch (e) {
      if (Api.isAuthError(e)) { toLogin(); return; }
      orders = [];
      App.showToast('订单加载失败：' + (e.message || ''), 'error');
    }
    fillOrderSelect();
  }

  function itemIdOf(item) {
    var id = item.orderItemId;
    if (id === undefined || id === null) id = item.itemId;
    if (id === undefined || id === null) id = item.id;
    return id === undefined || id === null ? '' : String(id);
  }

  function fillOrderSelect() {
    var html = '<option value="">请选择订单</option>';
    orders.forEach(function (o) {
      var label = (o.orderNo || '') + '　' + (o.statusText || (App.ORDER_STATUS[o.status] || [o.status])[0] || '') +
        '　￥' + App.formatPrice(o.totalAmount);
      html += '<option value="' + App.escapeHtml(o.orderNo) + '">' + App.escapeHtml(label) + '</option>';
      itemsByOrder[o.orderNo] = o.items || [];
    });
    els.orderSelect.innerHTML = html;
    resetItemSelect();
    prefillFromQuery();
  }

  function resetItemSelect() {
    els.itemSelect.innerHTML = '<option value="">请先选择订单</option>';
    els.itemSelect.disabled = true;
  }

  function fillItemSelect(orderNo) {
    var items = itemsByOrder[orderNo] || [];
    if (!items.length) {
      els.itemSelect.innerHTML = '<option value="">该订单暂无商品明细</option>';
      els.itemSelect.disabled = true;
      return;
    }
    var html = '<option value="">请选择商品</option>';
    var missing = 0;
    items.forEach(function (it) {
      var id = itemIdOf(it);
      if (!id) missing += 1;
      html += '<option value="' + App.escapeHtml(id) + '"' + (id ? '' : ' disabled') + '>'
        + App.escapeHtml(it.productName || '商品') + ' × ' + (it.quantity || 1)
        + (id ? '' : '（缺少条目 ID）') + '</option>';
    });
    els.itemSelect.innerHTML = html;
    els.itemSelect.disabled = false;
    els.formHint.textContent = missing ? '部分明细缺少条目 ID，需后端在订单明细中返回 orderItemId' : '';
    App.fieldError(els.errors.item, '');
  }

  function prefillFromQuery() {
    var params = new URLSearchParams(location.search);
    var orderNo = params.get('orderNo');
    var itemId = params.get('orderItemId');
    if (!orderNo) return;
    var exists = orders.some(function (o) { return String(o.orderNo) === String(orderNo); });
    if (!exists) return;
    els.orderSelect.value = orderNo;
    fillItemSelect(orderNo);
    if (itemId) els.itemSelect.value = String(itemId);
  }

  els.orderSelect.addEventListener('change', function () {
    App.fieldError(els.errors.order, '');
    if (this.value) fillItemSelect(this.value);
    else resetItemSelect();
  });

  els.itemSelect.addEventListener('change', function () { App.fieldError(els.errors.item, ''); });

  /* ==================== 图片 ==================== */

  els.imagePick.addEventListener('click', function () { els.imageInput.click(); });

  els.imageInput.addEventListener('change', function () {
    var remain = MAX_IMAGES - images.length;
    if (remain <= 0) { App.showToast('最多只能上传 ' + MAX_IMAGES + ' 张图片', 'error'); els.imageInput.value = ''; return; }
    App.readImagesAsDataUrl(els.imageInput.files, remain, function (list) {
      images = images.concat(list);
      renderImages();
      els.imageInput.value = '';
    });
  });

  function renderImages() {
    els.imageCount.textContent = '已选 ' + images.length + ' / ' + MAX_IMAGES;
    if (!images.length) { els.imagePreview.innerHTML = ''; return; }
    var html = '';
    images.forEach(function (src, idx) {
      html += '<span style="position:relative;display:inline-block">'
        + '<img src="' + App.escapeHtml(src) + '" alt="凭证 ' + (idx + 1) + '">'
        + '<button type="button" class="btn btn-ghost-danger btn-xs" data-img-del="' + idx +
          '" style="position:absolute;top:-8px;right:-8px;padding:0 6px;line-height:18px">×</button>'
        + '</span>';
    });
    els.imagePreview.innerHTML = html;
  }

  els.imagePreview.addEventListener('click', function (e) {
    var btn = e.target.closest ? e.target.closest('[data-img-del]') : null;
    if (!btn) return;
    images.splice(Number(btn.getAttribute('data-img-del')), 1);
    renderImages();
  });

  /* ==================== 提交 ==================== */

  els.form.addEventListener('submit', async function (e) {
    e.preventDefault();
    var valid = true;

    if (!els.orderSelect.value) { App.fieldError(els.errors.order, '请选择订单'); valid = false; }
    else App.fieldError(els.errors.order, '');

    if (!els.itemSelect.value) { App.fieldError(els.errors.item, '请选择要申请售后的商品'); valid = false; }
    else App.fieldError(els.errors.item, '');

    var title = els.title.value.trim();
    if (!title) { App.fieldError(els.errors.title, '请填写标题'); valid = false; }
    else App.fieldError(els.errors.title, '');

    var desc = els.desc.value.trim();
    if (!desc) { App.fieldError(els.errors.desc, '请填写问题描述'); valid = false; }
    else App.fieldError(els.errors.desc, '');

    if (!valid) return;

    var body = {
      orderItemId: Number(els.itemSelect.value),
      type: els.type.value,
      title: title,
      description: desc
    };
    if (images.length) body.images = images.slice();

    App.setLoading(els.submit, true, '提交中');
    try {
      await Api.createAfterSale(body);
      App.showToast('售后申请已提交，等待商家处理', 'success');
      resetForm();
      loadAfterSales();
    } catch (err) {
      if (Api.isAuthError(err)) { toLogin(); return; }
      App.showToast(err.message || '提交失败', 'error');
    } finally {
      App.setLoading(els.submit, false);
    }
  });

  function resetForm() {
    els.form.reset();
    images = [];
    renderImages();
    resetItemSelect();
    Object.keys(els.errors).forEach(function (k) { App.fieldError(els.errors[k], ''); });
    els.formHint.textContent = '';
    prefillFromQuery();
  }

  /* ==================== 售后列表 ==================== */

  async function loadAfterSales() {
    App.show(els.listLoading, true);
    App.show(els.listBody, false);
    App.show(els.listEmpty, false);
    try {
      var data = await Api.listAfterSales();
      afterSales = (data && data.items) || [];
      renderList();
    } catch (e) {
      if (Api.isAuthError(e)) { toLogin(); return; }
      App.showToast(e.message || '售后记录加载失败', 'error');
      App.show(els.listEmpty, true);
    } finally {
      App.show(els.listLoading, false);
    }
  }

  function statusBadge(status) {
    return App.badgeHtml(App.AFTER_SALE_STATUS, status);
  }

  function renderList() {
    els.count.textContent = afterSales.length ? ('共 ' + afterSales.length + ' 条') : '';
    App.show(els.listEmpty, afterSales.length === 0);
    App.show(els.listBody, afterSales.length > 0);
    if (!afterSales.length) { els.list.innerHTML = ''; return; }

    var html = '';
    afterSales.forEach(function (as) {
      var cancelBtn = as.status === 'PENDING'
        ? '<button type="button" class="btn btn-ghost-danger btn-xs" data-as-cancel="' + App.escapeHtml(as.id) + '">撤销申请</button>'
        : '';
      html += '<div class="card" style="padding:12px 16px;margin-bottom:10px">'
        + '<div class="card-title-row" style="margin:0">'
          + '<b>' + App.escapeHtml(as.productName || '商品') + '</b>'
          + '<span>' + statusBadge(as.status) + '</span>'
        + '</div>'
        + '<p style="font-size:12.5px;color:var(--text-muted);margin:6px 0 2px">'
          + '订单 ' + App.escapeHtml(as.orderNo || '-')
          + '　类型：' + App.escapeHtml(App.AFTER_SALE_TYPE[as.type] || as.type || '-')
          + (as.result ? ('　处理结果：' + App.escapeHtml(App.AFTER_SALE_RESULT[as.result] || as.result)) : '')
          + '　提交时间：' + App.formatTime(as.createdAt)
        + '</p>'
        + '<div style="font-weight:600;margin-top:6px">' + App.escapeHtml(as.title || '') + '</div>'
        + '<p class="as-desc">' + App.escapeHtml(as.description || '') + '</p>'
        + renderThumbs(as.images)
        + '<div style="margin-top:8px">'
          + '<button type="button" class="btn btn-ghost btn-xs" data-as-detail="' + App.escapeHtml(as.id) + '">查看详情</button> '
          + cancelBtn
        + '</div>'
      + '</div>';
    });
    els.list.innerHTML = html;
  }

  function renderThumbs(list) {
    if (!list || !list.length) return '';
    var html = '<div class="as-images">';
    list.forEach(function (src) {
      html += '<img src="' + App.escapeHtml(App.resolveImageUrl(src)) + '" alt="凭证">';
    });
    return html + '</div>';
  }

  els.list.addEventListener('click', async function (e) {
    var detailBtn = e.target.closest ? e.target.closest('[data-as-detail]') : null;
    var cancelBtn = e.target.closest ? e.target.closest('[data-as-cancel]') : null;

    if (detailBtn) {
      openDetail(detailBtn.getAttribute('data-as-detail'));
      return;
    }

    if (cancelBtn) {
      if (!confirm('确定撤销该售后申请吗？撤销后需重新发起。')) return;
      App.setLoading(cancelBtn, true);
      try {
        await Api.cancelAfterSale(cancelBtn.getAttribute('data-as-cancel'));
        App.showToast('售后申请已撤销', 'success');
        loadAfterSales();
      } catch (err) {
        if (Api.isAuthError(err)) { toLogin(); return; }
        App.showToast(err.message || '撤销失败', 'error');
        loadAfterSales(); /* 409：商家可能已处理，刷新拿最新状态 */
      } finally {
        App.setLoading(cancelBtn, false);
      }
    }
  });

  /* ==================== 详情 ==================== */

  async function openDetail(id) {
    els.detailBody.innerHTML = '<div class="skeleton sk-line"></div><div class="skeleton sk-line short"></div>';
    els.detailModal.hidden = false;
    try {
      var as = await Api.getAfterSale(id);
      renderDetail(as);
    } catch (err) {
      if (Api.isAuthError(err)) { els.detailModal.hidden = true; toLogin(); return; }
      els.detailBody.innerHTML = '<p style="color:var(--danger)">加载失败：' + App.escapeHtml(err.message || '') + '</p>';
    }
  }

  function renderDetail(as) {
    if (!as) { els.detailBody.innerHTML = '<p>暂无数据</p>'; return; }
    els.detailBody.innerHTML =
        '<p style="font-size:13px;color:var(--text-muted);margin:0 0 8px">'
          + '订单 ' + App.escapeHtml(as.orderNo || '-')
          + '　' + statusBadge(as.status)
        + '</p>'
      + '<div class="form-field" style="margin-bottom:10px"><label>商品</label>'
        + '<div>' + App.escapeHtml(as.productName || '-') + '</div></div>'
      + '<div class="form-row">'
        + '<div class="form-field" style="margin-bottom:10px"><label>售后类型</label>'
          + '<div>' + App.escapeHtml(App.AFTER_SALE_TYPE[as.type] || as.type || '-') + '</div></div>'
        + '<div class="form-field" style="margin-bottom:10px"><label>处理结果</label>'
          + '<div>' + App.escapeHtml(as.result ? (App.AFTER_SALE_RESULT[as.result] || as.result) : '尚未处理') + '</div></div>'
      + '</div>'
      + '<div class="form-field" style="margin-bottom:10px"><label>标题</label>'
        + '<div>' + App.escapeHtml(as.title || '-') + '</div></div>'
      + '<div class="form-field" style="margin-bottom:10px"><label>问题描述</label>'
        + '<p class="as-desc">' + App.escapeHtml(as.description || '-') + '</p></div>'
      + renderThumbs(as.images)
      + '<p style="font-size:12px;color:var(--text-muted);margin-top:10px">提交时间：' + App.formatTime(as.createdAt) + '</p>';
  }

  els.detailClose.addEventListener('click', function () { els.detailModal.hidden = true; });

  /* ==================== 工具 ==================== */

  function toLogin() {
    Api.setCustomerSession(null);
    App.showToast('请先登录', 'error');
    setTimeout(function () {
      location.href = 'login.html?redirect=' + encodeURIComponent('after-sale.html');
    }, 800);
  }

  /* ==================== 启动 ==================== */

  App.renderCustomerNav();
  if (App.requireCustomerLogin('after-sale.html')) {
    loadOrders().then(loadAfterSales);
  }
})();
