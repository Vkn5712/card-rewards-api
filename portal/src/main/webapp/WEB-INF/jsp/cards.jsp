<%@ include file="header.jspf" %>
<h1>${staff ? 'All cards' : 'Your cards'}</h1>

<c:if test="${empty cards.content()}">
    <p class="empty">${staff ? 'No cards have been issued yet.' : 'You have no cards yet. Your bank will add them here when it issues one.'}</p>
</c:if>

<ul class="cards">
    <c:forEach items="${cards.content()}" var="card">
        <li>
            <a href="/cards/${card.id()}" class="card-row">
                <span class="number"><c:out value="${card.maskedNumber()}"/></span>
                <span class="holder"><c:out value="${card.holderName()}"/></span>
                <span class="amount"><span class="money">${card.availableCredit()}</span><small>available</small></span>
                <c:if test="${card.status() == 'BLOCKED'}"><span class="tag bad">Blocked</span></c:if>
            </a>
        </li>
    </c:forEach>
</ul>

<c:if test="${cards.totalPages() > 1}">
    <nav class="pager" aria-label="Pages">
        <c:if test="${cards.page() > 0}"><a href="/?page=${cards.page() - 1}">Newer</a></c:if>
        <span>Page ${cards.page() + 1} of ${cards.totalPages()}</span>
        <c:if test="${cards.page() + 1 < cards.totalPages()}"><a href="/?page=${cards.page() + 1}">Older</a></c:if>
    </nav>
</c:if>

<c:if test="${staff}">
    <section>
        <h2>Issue a card</h2>
        <form id="issue" class="fields" novalidate>
            <label>Customer's user id <input name="ownerId" required autocomplete="off"></label>
            <label>Name on card <input name="holderName" required autocomplete="off"></label>
            <label>Card number <input name="cardNumber" required inputmode="numeric" autocomplete="off"></label>
            <label>Credit limit (₹) <input name="creditLimit" required inputmode="decimal" autocomplete="off"></label>
            <button>Issue card</button>
        </form>
    </section>
</c:if>
<%@ include file="footer.jspf" %>
