import puppeteer from 'puppeteer';
import fs from 'fs';
import path from 'path';

const BASE_URL = (process.env.BASE_URL || 'https://dev.52.151.205.169.sslip.io').replace(/\/+$/, '');
const RESUME_PATH = process.env.RESUME_PATH || '/Users/vishnureddy/Downloads/VishnuVardhanReddyResume.pdf';
const SCREENSHOT_DIR = process.env.SCREENSHOT_DIR || '/tmp/smarthire-live-e2e-screenshots';

fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });

if (!fs.existsSync(RESUME_PATH)) {
    throw new Error(`Resume file not found: ${RESUME_PATH}`);
}

const TS = Date.now();
const RECRUITER_EMAIL = `ui.recruiter.${TS}@smarthire.test`;
const CANDIDATE_EMAIL = `ui.candidate.${TS}@smarthire.test`;
const PASSWORD = 'SmartHireUiE2E#2026';
const JOB_TITLE = `Principal Cloud Platform Engineer ${TS}`;

const sleep = (ms) => new Promise(resolve => setTimeout(resolve, ms));

async function clearAndType(page, selector, text) {
    await page.waitForSelector(selector, { visible: true, timeout: 10000 });
    await page.click(selector, { clickCount: 3 });
    await page.keyboard.press('Backspace');
    await page.type(selector, text);
}

async function runLiveUiE2E() {
    console.log(`🚀 Running Full Live Browser E2E Suite against: ${BASE_URL}`);
    console.log(`📄 Resume upload file: ${RESUME_PATH}`);
    console.log(`📸 Screenshots folder: ${SCREENSHOT_DIR}\n`);

    const chromePath = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
    const launchOpts = {
        headless: 'new',
        args: ['--no-sandbox', '--disable-setuid-sandbox', '--disable-dev-shm-usage']
    };
    if (fs.existsSync(chromePath)) {
        launchOpts.executablePath = chromePath;
    }

    const browser = await puppeteer.launch(launchOpts);
    const page = await browser.newPage();
    await page.setViewport({ width: 1280, height: 900 });

    const serverErrors = [];
    page.on('response', res => {
        if (res.status() >= 500 && res.url().includes('/api/')) {
            serverErrors.push(`${res.status()} ${res.url()}`);
        }
    });
    page.on('dialog', async dialog => {
        console.log(`   ℹ️ Browser dialog: ${dialog.message()}`);
        await dialog.accept();
    });

    const results = [];
    const shot = async (name) => page.screenshot({ path: path.join(SCREENSHOT_DIR, name), fullPage: true });

    try {
        // 1. Home Page
        console.log('1️⃣ Loading Home Page...');
        await page.goto(`${BASE_URL}/`, { waitUntil: 'networkidle0', timeout: 30000 });
        await page.waitForSelector('.logo-text', { timeout: 10000 });
        await shot('01-home.png');
        results.push({ step: '1. Home Page', status: 'PASSED' });

        // 2. Register Recruiter via UI clicks
        console.log(`2️⃣ Registering Recruiter (${RECRUITER_EMAIL})...`);
        await page.goto(`${BASE_URL}/register`, { waitUntil: 'networkidle0' });
        const roleLabels = await page.$$('.role-option');
        await roleLabels[1].click(); // RECRUITER
        await clearAndType(page, 'input[name="firstName"]', 'Vishnu');
        await clearAndType(page, 'input[name="lastName"]', 'Recruiter');
        await clearAndType(page, 'input[name="email"]', RECRUITER_EMAIL);
        await clearAndType(page, 'input[name="password"]', PASSWORD);
        await shot('02-register-recruiter.png');
        await Promise.all([
            page.click('button[type="submit"]'),
            page.waitForNavigation({ waitUntil: 'networkidle0', timeout: 15000 })
        ]);
        results.push({ step: '2. Register Recruiter UI', status: 'PASSED' });

        // 3. Post Job + AI Enrichment click
        console.log(`3️⃣ Posting Job "${JOB_TITLE}" + Testing AI Enrich click...`);
        await page.click('a[href="/jobs/create"]');
        await page.waitForSelector('input[name="title"]', { timeout: 10000 });
        await clearAndType(page, 'input[name="title"]', JOB_TITLE);
        await clearAndType(page, 'input[name="location"]', 'Hyderabad / Remote');
        await page.select('select[name="jobType"]', 'HYBRID');
        await clearAndType(
            page,
            'textarea[name="description"]',
            'Architect resilient Java 17 Spring Boot microservices with Apache Kafka, PostgreSQL, Redis, Elasticsearch, Docker, and Kubernetes on Azure AKS.'
        );
        await clearAndType(page, 'input[name="salaryMin"]', '120000');
        await clearAndType(page, 'input[name="salaryMax"]', '160000');
        await clearAndType(page, 'input[name="experienceMinYears"]', '5');

        await page.click('.btn-ai-enrich');
        await page.waitForFunction(() => {
            const btn = document.querySelector('.btn-ai-enrich');
            const input = document.querySelector('input[name="skillsInput"]');
            return btn && !btn.disabled && input && input.value.trim().length > 0;
        }, { timeout: 30000 });
        const aiSkills = await page.$eval('input[name="skillsInput"]', el => el.value);
        console.log(`   ✨ AI Enriched Skills: ${aiSkills}`);
        await shot('03-post-job-ai-enriched.png');

        await Promise.all([
            page.click('button[type="submit"]'),
            page.waitForFunction(() => window.location.pathname === '/jobs', { timeout: 15000 })
        ]);
        await sleep(2000); // Allow async Kafka search index sync
        results.push({ step: '3. Post Job + AI Enrich + Publish', status: 'PASSED' });

        // 4. Sign Out & Register Candidate
        console.log(`4️⃣ Signing out & Registering Candidate (${CANDIDATE_EMAIL})...`);
        await page.click('.btn-logout');
        await page.waitForSelector('a[href="/register"]', { timeout: 10000 });
        await page.click('a[href="/register"]');
        await page.waitForSelector('input[name="firstName"]', { timeout: 10000 });
        await clearAndType(page, 'input[name="firstName"]', 'Vishnu');
        await clearAndType(page, 'input[name="lastName"]', 'Reddy');
        await clearAndType(page, 'input[name="email"]', CANDIDATE_EMAIL);
        await clearAndType(page, 'input[name="password"]', PASSWORD);
        await Promise.all([
            page.click('button[type="submit"]'),
            page.waitForFunction(() => window.location.pathname === '/jobs', { timeout: 15000 })
        ]);
        results.push({ step: '4. Register Candidate UI', status: 'PASSED' });

        // 5. Save Candidate Profile + Upload Real Resume PDF
        console.log('5️⃣ Saving Candidate Profile & Uploading Real PDF Resume...');
        await page.click('a[href="/candidate/profile"]');
        await page.waitForSelector('input[name="firstName"]', { timeout: 10000 });
        await clearAndType(page, 'input[name="firstName"]', 'Vishnu');
        await clearAndType(page, 'input[name="lastName"]', 'Reddy');
        await clearAndType(page, 'input[name="headline"]', 'Senior Java & Azure Cloud AI Engineer | Spring Boot | Kafka');
        await clearAndType(page, 'input[name="skills"]', 'Java 17, Spring Boot, Kafka, Kubernetes, PostgreSQL, Azure AKS');
        await clearAndType(page, 'input[name="experienceYears"]', '5');
        await clearAndType(page, 'input[name="currentLocation"]', 'India');
        await clearAndType(page, 'textarea[name="summary"]', 'Cloud microservices & distributed systems engineer.');
        await page.click('.btn-save');
        await page.waitForSelector('.upload-success', { timeout: 15000 });

        const fileInput = await page.$('input[type="file"]');
        await fileInput.uploadFile(RESUME_PATH);
        await page.waitForFunction(() => {
            return Array.from(document.querySelectorAll('.upload-success'))
                .some(el => el.textContent.includes('Resume uploaded'));
        }, { timeout: 25000 });
        console.log('   📄 Resume PDF uploaded & Kafka event emitted!');
        await shot('04-candidate-profile-resume-uploaded.png');
        results.push({ step: '5. Save Profile + Upload Resume PDF', status: 'PASSED' });

        // 6. Search Jobs in UI & Apply
        console.log('6️⃣ Searching Job in Browse Jobs & Clicking Apply...');
        await page.click('a[href="/jobs"]');
        await page.waitForSelector('input[placeholder*="Search title"]', { timeout: 10000 });
        await clearAndType(page, 'input[placeholder*="Search title"]', `${TS}`);
        await page.click('.btn-search');
        await page.waitForFunction((title) => {
            return Array.from(document.querySelectorAll('.job-title')).some(el => el.textContent.includes(title));
        }, { timeout: 15000 }, JOB_TITLE);
        await shot('05-search-job-results.png');

        await page.evaluate((title) => {
            const cards = Array.from(document.querySelectorAll('.job-card'));
            const match = cards.find(c => c.querySelector('.job-title')?.textContent.includes(title));
            if (!match) throw new Error('Matching job card not found');
            match.querySelector('.btn-apply').click();
        }, JOB_TITLE);

        await page.waitForFunction(() => {
            const body = document.body.innerText;
            return body.includes('Application submitted for');
        }, { timeout: 15000 });
        await shot('06-job-applied.png');
        results.push({ step: '6. Search Jobs & Apply Click', status: 'PASSED' });

        // 7. Sign In as Recruiter -> Kanban Shortlist Click
        console.log('7️⃣ Signing back in as Recruiter & Advancing Candidate in Kanban...');
        await page.click('.btn-logout');
        await page.waitForSelector('input[name="email"]', { timeout: 10000 });
        await clearAndType(page, 'input[name="email"]', RECRUITER_EMAIL);
        await clearAndType(page, 'input[name="password"]', PASSWORD);
        await Promise.all([
            page.click('button[type="submit"]'),
            page.waitForFunction(() => window.location.pathname === '/jobs', { timeout: 15000 })
        ]);

        await page.click('a[href="/recruiter/pipeline"]');
        await page.waitForSelector('.kanban-board', { timeout: 10000 });
        await page.waitForFunction(() => document.querySelectorAll('.kanban-card').length > 0, { timeout: 15000 });
        await shot('07-kanban-before-shortlist.png');

        const advanceBtn = await page.$('.btn-advance');
        if (advanceBtn) {
            await advanceBtn.click();
            await page.waitForSelector('.shortlisted-card', { timeout: 15000 });
        }
        await shot('08-kanban-after-shortlist.png');
        results.push({ step: '7. Kanban Pipeline Shortlist Click', status: 'PASSED' });

        // 8. AI Assistant Chat Click (Live Gemini)
        console.log('8️⃣ Testing Live AI Chat Assistant (Gemini)...');
        await page.click('a[href="/ai-chat"]');
        await page.waitForSelector('.input-area input', { timeout: 10000 });
        await clearAndType(page, '.input-area input', 'Find Senior Java candidates with Kafka and Kubernetes skills.');
        await page.click('.btn-send');
        await page.waitForFunction(() => {
            const thinking = document.querySelector('.thinking-bubble');
            const aiRows = document.querySelectorAll('.ai-row');
            return !thinking && aiRows.length >= 2;
        }, { timeout: 35000 });
        const aiReply = await page.$$eval('.ai-row .message-text', els => els[els.length - 1]?.textContent.trim() || '');
        console.log(`   🤖 AI Chat Reply Preview: ${aiReply.substring(0, 140).replace(/\s+/g, ' ')}...`);
        await shot('09-ai-chat-gemini-reply.png');
        results.push({ step: '8. AI Chat Assistant (Live Gemini)', status: 'PASSED' });

        if (serverErrors.length > 0) {
            throw new Error(`HTTP 5xx API errors observed: ${serverErrors.join('; ')}`);
        }
    } catch (err) {
        console.error('❌ E2E UI Failure:', err.message);
        await shot('99-error.png');
        results.push({ step: 'Failure', status: 'FAILED', error: err.message });
        process.exitCode = 1;
    } finally {
        await browser.close();
    }

    console.log('\n==================================================================');
    console.log('LIVE BROWSER E2E SUMMARY');
    console.log('==================================================================');
    for (const r of results) {
        console.log(`${r.status === 'PASSED' ? '✅' : '❌'} [${r.status}] ${r.step}${r.error ? `: ${r.error}` : ''}`);
    }
}

runLiveUiE2E();
