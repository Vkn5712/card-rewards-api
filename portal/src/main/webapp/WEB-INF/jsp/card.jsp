<%@ include file="header.jspf" %>
<div id="card" data-id="${card.id()}" data-staff="${staff}">
    <p><a href="/">${staff ? 'All cards' : 'Your cards'}</a></p>
    <div class="title">
        <div>
            <h1 class="number"><c:out value="${card.maskedNumber()}"/></h1>
            <p class="holder"><c:out value="${card.holderName()}"/>
                <c:if test="${card.status() == 'BLOCKED'}"><span class="tag bad">Blocked</span></c:if></p>
        </div>
        <c:choose>
            <c:when test="${card.status() == 'ACTIVE'}"><button id="block" class="danger">Block card</button></c:when>
            <c:when test="${staff}"><button id="unblock">Unblock card</button></c:when>
            <c:otherwise><p class="note">To unblock this card, call customer care.</p></c:otherwise>
        </c:choose>
    </div>

    <dl class="figures">
        <div><dt>Available credit</dt><dd id="available" class="money">${card.availableCredit()}</dd></div>
        <div><dt>Credit limit</dt><dd class="money">${card.creditLimit()}</dd></div>
        <div><dt>Reward points</dt><dd id="points" class="count">${card.rewardPoints()}</dd></div>
    </dl>

    <div class="columns">
        <section>
            <h2>Spending</h2>
            <label>Month <input type="month" id="month"></label>
            <div id="spending" aria-live="polite"></div>
        </section>
        <c:if test="${not staff}">
            <section>
                <h2>Redeem points</h2>
                <form id="redeem" class="fields" novalidate>
                    <label>Points to redeem <input name="points" inputmode="numeric" autocomplete="off"></label>
                    <button>Redeem</button>
                </form>
            </section>
        </c:if>
    </div>

    <section>
        <div class="title">
            <h2>Transactions</h2>
            <label>Show
                <select id="status">
                    <option value="">Everything</option>
                    <option value="APPROVED">Approved</option>
                    <option value="DECLINED">Declined</option>
                    <option value="REVERSED">Reversed</option>
                </select>
            </label>
        </div>
        <table>
            <thead><tr><th>Date</th><th>Merchant</th><th>Result</th><th class="right">Points</th><th class="right">Amount</th></tr></thead>
            <tbody id="transactions"></tbody>
        </table>
        <nav class="pager" aria-label="Pages of transactions">
            <button id="newer" class="quiet">Newer</button>
            <span id="page"></span>
            <button id="older" class="quiet">Older</button>
        </nav>
    </section>
</div>
<%@ include file="footer.jspf" %>
