const MAX_DAYS = 14;
const MAX_RUNS = 20;
const SENTIMENTS = ["positive", "neutral", "negative"];
const STATUS_ICONS = { OK: "✓", FAILED: "✕", SKIPPED: "–" };

const message = document.getElementById("message");

loadMetrics();

async function loadMetrics() {
    try {
        const response = await fetch("metrics", { cache: "no-store" });
        if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
        }
        show(await response.json());
    } catch (error) {
        console.error(error);
        message.textContent = "The metrics are not available. The reason is in the log of the service.";
    }
}

function show(metrics) {
    if (metrics.runs.length === 0) {
        message.textContent = "There are no runs yet. Reload this page after the first scheduled ingestion.";
        return;
    }

    showTotals(metrics);
    showDays(metrics.runs);
    showRuns(metrics.runs);

    message.hidden = true;
    document.getElementById("dashboard").hidden = false;
}

function showTotals(metrics) {
    const totals = {
        "Fetched": metrics.total_fetched,
        "Positive": metrics.positive_count,
        "Neutral": metrics.neutral_count,
        "Negative": metrics.negative_count,
        "Failed requests": metrics.failed_requests,
    };

    for (const [name, value] of Object.entries(totals)) {
        const card = document.createElement("div");
        card.append(element("dt", name), element("dd", value.toLocaleString("en")));
        document.getElementById("totals").append(card);
    }
}

function showDays(runs) {
    const days = groupByDay(runs).slice(-MAX_DAYS).reverse();
    // Every bar uses the same scale, so that the days can be compared
    const largestDay = Math.max(1, ...days.map(total));

    for (const day of days) {
        const bar = element("div", "", "bar");
        for (const sentiment of SENTIMENTS.filter(name => day[name] > 0)) {
            const segment = element("span", "", sentiment);
            segment.style.width = `${100 * day[sentiment] / largestDay}%`;
            bar.append(segment);
        }

        const chart = element("td", "", "chart");
        chart.append(bar);

        const row = document.createElement("tr");
        row.append(
            element("td", day.name),
            chart,
            ...SENTIMENTS.map(name => element("td", day[name], "number")));
        document.getElementById("days").append(row);
    }
}

function groupByDay(runs) {
    const days = new Map();

    for (const run of runs) {
        const name = new Date(run.started_at).toLocaleDateString("en-GB", { dateStyle: "medium" });
        const day = days.get(name) ?? { name, positive: 0, neutral: 0, negative: 0 };
        SENTIMENTS.forEach(sentiment => day[sentiment] += run[`${sentiment}_count`]);
        days.set(name, day);
    }

    return [...days.values()];
}

function total(day) {
    return day.positive + day.neutral + day.negative;
}

function showRuns(runs) {
    for (const run of runs.slice(-MAX_RUNS).reverse()) {
        const started = new Date(run.started_at).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });

        const row = document.createElement("tr");
        row.append(
            element("td", started),
            element("td", run.source),
            element("td", `${STATUS_ICONS[run.status]} ${run.status}`),
            element("td", run.total_fetched, "number"),
            element("td", run.created, "number"),
            element("td", run.reason ?? "", "reason"));
        document.getElementById("runs").append(row);
    }
}

/** Uses textContent, so a text received from an API can never be executed as HTML. */
function element(tag, text, className = "") {
    const node = document.createElement(tag);
    node.textContent = text;
    node.className = className;
    return node;
}
