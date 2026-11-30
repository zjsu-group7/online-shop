/* ============================================================
   买家端 · 我的订单：7 态展示 + 倒序翻页 + 支付 / 物流 / 确认收货 / 取消 / 售后入口
   对应接口：
     GET  /api/orders?page=&size=                 我的订单
     POST /api/orders/{orderNo}/pay               { channel } → { order, payment }
     GET  /api/orders/{orderNo}/logistics         → LogisticsView
     POST /api/orders/{orderNo}/confirm-receipt   → OrderView
     POST /api/orders/{orderNo}/cancel            → OrderView
   状态（对外码）：SUBMITTED / UNPAID / PAID / CONFIRMED / PACKED / SHIPPED / COMPLETED / CANCELLED
   单品小铺 · 迭代 5（挑战需求 C）· 邱圣洁
   ============================================================ */
(function () {
  'use strict';

  var App = window.App;
  var Api = window.Api;
  var $ = function (id) { return document.getElementById(id); };

  var PAGE_SIZE = 10;
  var page = 1;
  var total = 0;

  var payOrderNo = null;

  var els = {
    loading: $('orders-loading'),
    empty: $('orders-empty'),
    body: $('orders-body'),
    list: $('orders-list'),
    pager: $('orders-pagination'),
    count: $('orders-count'),
    /* 支付弹窗 */
    payModal: $('pay-modal'),
    payOrder: $('pay-modal-order'),
    payAmount: $('pay-modal-amount'),
    payChannel: $('pay-channel'),
    payConfirm: $('pay-confirm'),
    payCancel: $('pay-cancel'),
    /* 物流弹窗 */
    logisticsModal: $('logistics-modal'),
    logisticsHead: $('logistics-head'),
    logisticsBody: $('logistics-body'),
    logisticsClose: $('logistics-close')
  };

  /* ==================== 加载 ==================== */

  async function load() {
    App.show(els.loading, true);
    App.show(els.body, false);
    App.show(els.empty, false);
    try {
      var data = await Api.listMyOrders(page, PAGE_SIZE);
      total = Number(data && data.total) || 0;
      var items = (data && data.items) || [];
      els.count.textContent = total ? ('共 ' + total + ' 单') : '';
      App.show(els.empty, items.length === 0);
      App.show(els.body, items.length > 0);
      if (items.length) renderList(items);
    } catch (e) {
      if (Api.isAuthError(e)) { toLogin(); return; }
      App.showToast(e.message || '加载失败', 'error');
    } finally {
      App.show(els.loading, false);
    }
  }

  /* ==================== 动作判定 ====================
     按钮显隐优先读后端 allowedActions；后端未升级时按状态兜底 */

  function hasAction(o, code) {
    return (o.allowedActions || []).indexOf(code) >= 0;
  }

  function canPay(o) {
    return o.status === 'SUBMITTED' || o.status === 'UNPAID' || hasAction(o, 'PAY');
  }

  function canConfirmReceipt(o) {
    return o.status === 'SHIPPED' || hasAction(o, 'CONFIRM_RECEIPT');
  }

  function canViewLogistics(o) {
    return o.status === 'SHIPPED' || o.status === 'COMPLETED' || !!o.trackingNo;
  }

  function canCancel(o) {
    return ['SUBMITTED', 'UNPAID', 'PENDING', 'CONFIRMED', 'PACKED'].indexOf(o.status) >= 0;
  }

  function itemIdOf(it) {
    var id = it.orderItemId;
    if (id === undefined || id === null) id = it.itemId;
    if (id === undefined || id === null) id = it.id;
    return id === undefined || id === null ? '' : String(id);
  }

  /* ==================== 渲染 ==================== */

  function renderList(items) {
    var html = '';
    items.forEach(function (o) {
      var rows = (o.items || []).map(function (it) {
        return '<li>' + App.escapeHtml(it.productName || '商品') +
          ' × ' + it.quantity + '　￥' + App.formatPrice(it.unitPrice) +
          (it.available === false ? ' <span class="badge badge-failed">无货</span>' : '') + '</li>';
      }).join('');

      var statusHtml = o.statusText
        ? '<span class="badge ' + ((App.ORDER_STATUS[o.status] || [])[1] || 'badge-offshelf') + '">' + App.escapeHtml(o.statusText) + '</span>'
        : App.badgeHtml(App.ORDER_STATUS, o.status);

      var btns = '';
      if (canPay(o)) {
        btns += '<button type="button" class="btn btn-primary btn-xs" data-pay="' + App.escapeHtml(o.orderNo) +
          '" data-amount="' + App.escapeHtml(o.totalAmount) + '">去支付</button> ';
      }
      if (canViewLogistics(o)) {
        btns += '<button type="button" class="btn btn-ghost btn-xs" data-logistics="' + App.escapeHtml(o.orderNo) + '">查看物流</button> ';
      }
      if (canConfirmReceipt(o)) {
        btns += '<button type="button" class="btn btn-primary btn-xs" data-confirm="' + App.escapeHtml(o.orderNo) + '">确认收货</button> ';
      }
      if (canCancel(o)) {
        btns += '<button type="button" class="btn btn-ghost-danger btn-xs" data-cancel="' + App.escapeHtml(o.orderNo) + '">取消订单</button> ';
      }
      if (o.status !== 'CANCELLED') {
        btns += '<a class="btn btn-ghost btn-xs" href="after-sale.html?orderNo=' +
          encodeURIComponent(o.orderNo || '') + '">申请售后</a>';
      }

      var payHint = (o.status === 'SUBMITTED' || o.status === 'UNPAID' || o.status === 'PENDING')
        ? '<p class="field-hint" style="margin:6px 0 0">待支付订单请在 24 小时内完成支付，超时系统自动取消并释放库存</p>'
        : '';

      html += '<section class="card" style="margin-bottom:12px">'
        + '<div class="card-title-row">'
          + '<h4 class="card-title" style="margin:0">订单 ' + App.escapeHtml(o.orderNo || '') + '</h4>'
          + '<span>' + statusHtml + '</span>'
        + '</div>'
        + '<ul class="order-items-list">' + rows + '</ul>'
        + '<p style="font-size:13px;color:var(--text-muted);margin:8px 0 0">'
          + '合计：<b style="color:var(--danger)">￥' + App.formatPrice(o.totalAmount) + '</b>'
          + '　共 ' + (o.itemCount || (o.items || []).length) + ' 种商品'
          + '　下单时间：' + App.formatTime(o.createdAt)
          + (o.cancelReason ? ('　取消原因：' + App.escapeHtml(o.cancelReason)) : '')
        + '</p>'
        + payHint
        + '<div style="margin-top:10px">' + btns + '</div>'
        + '</section>';
    });
    els.list.innerHTML = html;
    App.renderPagination(els.pager, page, PAGE_SIZE, total, function (p) {
      page = p;
      load();
    });
  }

  /* ==================== 列表操作 ==================== */

  els.list.addEventListener('click', function (e) {
    var payBtn = e.target.closest ? e.target.closest('[data-pay]') : null;
    var logBtn = e.target.closest ? e.target.closest('[data-logistics]') : null;
    var confirmBtn = e.target.closest ? e.target.closest('[data-confirm]') : null;
    var cancelBtn = e.target.closest ? e.target.closest('[data-cancel]') : null;

    if (payBtn) {
      openPay(payBtn.getAttribute('data-pay'), Number(payBtn.getAttribute('data-amount')) || 0);
      return;
    }
    if (logBtn) {
      openLogistics(logBtn.getAttribute('data-logistics'));
      return;
    }
    if (confirmBtn) {
      confirmReceipt(confirmBtn);
      return;
    }
    if (cancelBtn) {
      cancelOrder(cancelBtn);
    }
  });

  /* ---------- 取消订单 ---------- */

  async function cancelOrder(btn) {
    var orderNo = btn.getAttribute('data-cancel');
    if (!confirm('确定取消该订单吗？取消后释放锁定库存，订单保留在历史中。')) return;
    App.setLoading(btn, true);
    try {
      await Api.cancelMyOrder(orderNo);
      App.showToast('订单已取消', 'success');
      load();
    } catch (err) {
      if (Api.isAuthError(err)) { toLogin(); return; }
      App.showToast(err.message || '取消失败', 'error');
      load();
    } finally {
      App.setLoading(btn, false);
    }
  }

  /* ---------- 支付 ---------- */

  function openPay(orderNo, amount) {
    payOrderNo = orderNo;
    els.payOrder.textContent = '订单号 ' + orderNo;
    els.payAmount.textContent = '￥' + App.formatPrice(amount);
    els.payModal.hidden = false;
  }

  function closePay() {
    els.payModal.hidden = true;
    payOrderNo = null;
  }

  els.payCancel.addEventListener('click', closePay);

  els.payConfirm.addEventListener('click', async function () {
    if (!payOrderNo) return;
    var channel = els.payChannel.value;
    App.setLoading(els.payConfirm, true, '支付中');
    try {
      await Api.payOrder(payOrderNo, channel);
      App.showToast('支付成功，订单已转为已支付', 'success');
      closePay();
      load();
    } catch (err) {
      if (Api.isAuthError(err)) { closePay(); toLogin(); return; }
      App.showToast(err.message || '支付失败', 'error');
      if (err.status === 400) { closePay(); load(); } /* 状态已变化：刷新 */
    } finally {
      App.setLoading(els.payConfirm, false);
    }
  });

  /* ---------- 确认收货 ---------- */

  async function confirmReceipt(btn) {
    var orderNo = btn.getAttribute('data-confirm');
    if (!confirm('确认已收到商品吗？确认后订单将变为「交易完成」，不可撤销。')) return;
    App.setLoading(btn, true, '确认中');
    try {
      await Api.confirmReceipt(orderNo);
      App.showToast('已确认收货，交易完成', 'success');
      load();
    } catch (err) {
      if (Api.isAuthError(err)) { toLogin(); return; }
      App.showToast(err.message || '确认收货失败', 'error');
      load();
    } finally {
      App.setLoading(btn, false);
    }
  }

  /* ---------- 物流查询 ---------- */

  async function openLogistics(orderNo) {
    els.logisticsHead.textContent = '订单号 ' + orderNo;
    els.logisticsBody.innerHTML = '<div class="skeleton sk-line"></div><div class="skeleton sk-line short"></div>';
    els.logisticsModal.hidden = false;
    try {
      var data = await Api.getLogistics(orderNo);
      renderLogistics(data || {});
    } catch (err) {
      if (Api.isAuthError(err)) { els.logisticsModal.hidden = true; toLogin(); return; }
      els.logisticsBody.innerHTML = '<p style="color:var(--danger);font-size:13px">' +
        App.escapeHtml(err.message || '物流信息加载失败') + '</p>';
    }
  }

  function renderLogistics(data) {
    var carrierText = data.carrierText || App.CARRIERS[data.carrier] || data.carrier || '-';
    var statusText = App.LOGISTICS_STATUS[data.status] || data.status || '-';
    els.logisticsHead.textContent = '订单号 ' + (data.orderNo || '-');
    els.logisticsBody.innerHTML =
        '<p style="font-size:13.5px;margin:0 0 4px">'
          + '物流商：<b>' + App.escapeHtml(carrierText) + '</b>'
          + '　运单号：<b>' + App.escapeHtml(data.trackingNo || '-') + '</b>'
        + '</p>'
      + '<p style="font-size:13.5px;margin:0">当前状态：'
        + '<span class="badge badge-order-shipped">' + App.escapeHtml(statusText) + '</span></p>'
      + renderTraces(data.traces);
  }

  function renderTraces(traces) {
    if (!traces || !traces.length) {
      return '<p class="field-hint" style="margin-top:12px">暂无物流轨迹</p>';
    }
    var html = '<ul class="trace-list">';
    traces.forEach(function (t) {
      html += '<li class="trace-item">'
        + '<div class="trace-time">' + App.formatTime(t.time) + '</div>'
        + '<div class="trace-desc"><b>' + App.escapeHtml(App.LOGISTICS_STATUS[t.status] || t.statusText || t.status || '') + '</b>'
        + (t.description ? ('　' + App.escapeHtml(t.description)) : '') + '</div>'
      + '</li>';
    });
    return html + '</ul>';
  }

  els.logisticsClose.addEventListener('click', function () { els.logisticsModal.hidden = true; });

  /* ==================== 工具 ==================== */

  function toLogin() {
    Api.setCustomerSession(null);
    App.showToast('请先登录', 'error');
    setTimeout(function () {
      location.href = 'login.html?redirect=' + encodeURIComponent('orders.html');
    }, 800);
  }

  /* ==================== 启动 ==================== */

  App.renderCustomerNav();
  load();
})();
