/* Behaviour of the portal pages. Text from the server is only ever added with .text(), never .html(),
   so a merchant called "<script>" is shown as that text. */
$(function () {
    'use strict';

    const rupees = new Intl.NumberFormat('en-IN', {style: 'currency', currency: 'INR'});
    const counts = new Intl.NumberFormat('en-IN');
    const dates = new Intl.DateTimeFormat('en-IN', {dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata'});
    const words = {
        APPROVED: 'Approved', DECLINED: 'Declined', REVERSED: 'Reversed',
        TRAVEL: 'Travel', DINING: 'Dining', GROCERY: 'Groceries', FUEL: 'Fuel', SHOPPING: 'Shopping', OTHER: 'Other'
    };

    $('.money').text((_, amount) => rupees.format(amount));
    $('.count').text((_, count) => counts.format(count));

    function call(method, url, data) {
        return $.ajax({
            method, url,
            headers: {'X-CSRF-TOKEN': $('meta[name=csrf-token]').attr('content')},
            contentType: 'application/json',
            data: method === 'GET' ? data : data && JSON.stringify(data)
        }).fail(response => {
            if (response.status === 401) {
                location.reload(); // the session is over; a page load leads to the login page
                return;
            }
            const problem = response.responseJSON || {};
            const fields = Object.entries(problem.errors || {}).map(([field, error]) => labels[field] + ' ' + error);
            say(fields.length ? fields.join('. ') + '.'
                : problem.detail || 'That did not work. Please try again in a moment.', true);
        });
    }

    const labels = {
        ownerId: "Customer's user id", holderName: 'Name on card', cardNumber: 'Card number',
        creditLimit: 'Credit limit', points: 'Points to redeem'
    };

    function say(text, isError) {
        $('#message').text(text).toggleClass('bad', !!isError).prop('hidden', false);
    }

    /* Shown after the next page load. */
    function reloadSaying(text, url) {
        sessionStorage.setItem('message', text);
        location.assign(url || location.href);
    }

    const waiting = sessionStorage.getItem('message');
    if (waiting) {
        sessionStorage.removeItem('message');
        say(waiting);
    }

    /* Runs an action once, however many times the button is pressed while it is going on. */
    function once(button, action) {
        const $button = $(button).prop('disabled', true);
        action().always(() => $button.prop('disabled', false));
    }

    $('#issue').on('submit', function (event) {
        event.preventDefault();
        const card = Object.fromEntries(new FormData(this));
        once($('button', this), () => call('POST', '/ajax/cards', card)
            .done(issued => reloadSaying('Card issued.', '/cards/' + issued.id)));
    });

    const $card = $('#card');
    if (!$card.length) {
        return;
    }
    const base = '/ajax/cards/' + $card.data('id');
    const staff = $card.data('staff');
    let page = 0;
    let latest = 0;

    function showTransactions() {
        const request = ++latest; // a slow answer to an earlier click must not replace a newer one
        call('GET', base + '/transactions', {page, status: $('#status').val() || undefined}).done(result => {
            if (request !== latest) {
                return;
            }
            const rows = result.content.map(row => {
                const $result = $('<td>').append($('<span class="tag">').text(words[row.status])
                    .toggleClass('bad', row.status === 'DECLINED'));
                if (row.declineMessage) {
                    $result.append($('<small>').text(row.declineMessage));
                }
                if (staff && row.status === 'APPROVED') {
                    $result.append($('<button class="quiet reverse">Reverse</button>').data('id', row.id));
                }
                return $('<tr>').append(
                    $('<td>').text(dates.format(new Date(row.createdAt))),
                    $('<td>').text(row.merchantName).append($('<small>').text(words[row.merchantCategory])),
                    $result,
                    $('<td class="right points">').text(row.pointsEarned && row.status === 'APPROVED' ? '+' + counts.format(row.pointsEarned) : ''),
                    $('<td class="right">').text(rupees.format(row.amount)));
            });
            $('#transactions').empty().append(rows.length ? rows
                : $('<tr>').append($('<td colspan="5" class="empty">').text('No transactions to show.')));
            $('#page').text('Page ' + (page + 1) + ' of ' + Math.max(1, result.totalPages));
            $('#newer').prop('disabled', page === 0);
            $('#older').prop('disabled', page + 1 >= result.totalPages);
        });
    }

    function showSpending() {
        const month = $('#month').val();
        if (!month) {
            return;
        }
        call('GET', base + '/spending', {month}).done(summary => {
            const $list = $('<ul class="spending">').append(summary.categories.map(category => $('<li>').append(
                $('<span>').text(words[category.category]),
                $('<meter min="0">').attr({max: summary.total, value: category.total}),
                $('<span class="right">').text(rupees.format(category.total)))));
            $('#spending').empty().append(
                $('<p class="total">').text(rupees.format(summary.total)),
                summary.categories.length ? $list : $('<p class="empty">').text('Nothing spent this month.'));
        });
    }

    $('#block').on('click', function () {
        if (confirm('Block this card? Every purchase will be declined until card operations unblock it.')) {
            once(this, () => call('POST', base + '/block').done(() => reloadSaying('Card blocked.')));
        }
    });
    $('#unblock').on('click', function () {
        once(this, () => call('POST', base + '/unblock').done(() => reloadSaying('Card unblocked.')));
    });
    $('#redeem').on('submit', function (event) {
        event.preventDefault();
        const points = Number(this.points.value);
        if (!Number.isInteger(points) || points < 100) {
            say('Enter at least 100 points, as a whole number.', true);
            return;
        }
        once($('button', this), () => call('POST', base + '/redemptions', {points}).done(rewards => {
            $('#points').text(counts.format(rewards.balance));
            this.reset();
            say(counts.format(points) + ' points redeemed.');
        }));
    });
    $('#transactions').on('click', '.reverse', function () {
        once(this, () => call('POST', '/ajax/transactions/' + $(this).data('id') + '/reversal')
            .done(() => reloadSaying('Purchase reversed.')));
    });
    $('#status').on('change', () => { page = 0; showTransactions(); });
    $('#newer').on('click', () => { page--; showTransactions(); });
    $('#older').on('click', () => { page++; showTransactions(); });
    $('#month').val(new Intl.DateTimeFormat('en-CA', {year: 'numeric', month: '2-digit', timeZone: 'Asia/Kolkata'})
        .format(new Date()).slice(0, 7)).on('change', showSpending);

    showTransactions();
    showSpending();
});
