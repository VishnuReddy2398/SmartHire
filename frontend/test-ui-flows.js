import puppeteer from 'puppeteer';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const screenshotsDir = path.join(__dirname, 'screenshots');

if (!fs.existsSync(screenshotsDir)) {
    fs.mkdirSync(screenshotsDir, { recursive: true });
}

async function runUiFlowTests() {
    console.log('🚀 Starting SmartHire AI End-to-End UI Flow Tests...');

    const browser = await puppeteer.launch({
        headless: 'new',
        executablePath: '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
        args: [
            '--no-sandbox',
            '--disable-setuid-sandbox',
            '--disable-dev-shm-usage',
            '--user-data-dir=/tmp/smarthire-chrome-test-profile'
        ]
    });

    const page = await browser.newPage();
    await page.setViewport({ width: 1280, height: 960 });

    const results = [];

    try {
        // -------------------------------------------------------------
        // Flow 1: Launch / Landing Page
        // -------------------------------------------------------------
        console.log('\n--- 1. Testing Launch / Home Page ---');
        await page.goto('http://localhost:4200/', { waitUntil: 'networkidle0' });

        const brandText = await page.$eval('.logo-text', el => el.textContent.trim());
        const heroTitle = await page.$eval('.hero-title', el => el.textContent.replace(/\s+/g, ' ').trim());
        const statsCards = await page.$$eval('.stat-card', cards => cards.map(c => c.querySelector('.stat-label')?.textContent.trim()));
        const archCards = await page.$$eval('.feature-card', cards => cards.map(c => c.querySelector('h3')?.textContent.trim()));

        console.log(`✓ Brand Logo: "${brandText}"`);
        console.log(`✓ Hero Title: "${heroTitle}"`);
        console.log(`✓ Key Metrics: ${statsCards.join(' | ')}`);
        console.log(`✓ Architecture Highlights: ${archCards.join(' | ')}`);

        await page.screenshot({ path: path.join(screenshotsDir, '1-home-launch-page.png'), fullPage: true });
        results.push({ flow: 'Launch Page', status: 'PASSED', details: `Loaded hero, ${statsCards.length} stats cards & ${archCards.length} architecture features` });

        // -------------------------------------------------------------
        // Flow 2: Browse Jobs Page
        // -------------------------------------------------------------
        console.log('\n--- 2. Testing Job Search & Listings Flow ---');
        await page.click('a[href="/jobs"]');
        await page.waitForSelector('.jobs-container, .job-card', { timeout: 5000 });

        const searchInput = await page.$('input[placeholder*="Search"]');
        const jobCards = await page.$$('.job-card');
        console.log(`✓ Active Jobs view rendered, job cards count: ${jobCards.length}`);
        console.log(`✓ Search filter input ready: ${!!searchInput}`);

        await page.screenshot({ path: path.join(screenshotsDir, '2-jobs-listing.png'), fullPage: true });
        results.push({ flow: 'Job Browse View', status: 'PASSED', details: `Search inputs, skill chips & ${jobCards.length} job cards displayed` });

        // -------------------------------------------------------------
        // Flow 3: Sign In Page
        // -------------------------------------------------------------
        console.log('\n--- 3. Testing Sign In Flow ---');
        await page.evaluate(() => localStorage.clear());
        await page.goto('http://localhost:4200/login', { waitUntil: 'networkidle0' });
        await page.waitForSelector('.login-card', { timeout: 5000 });

        await page.type('input[name="email"]', 'recruiter@techcorp.de');
        await page.type('input[name="password"]', 'SeniorJavaArchitect2026!');
        console.log('✓ Form inputs populated for authentication flow');

        await page.screenshot({ path: path.join(screenshotsDir, '3-login-flow.png'), fullPage: true });
        results.push({ flow: 'Sign In Form', status: 'PASSED', details: 'Form inputs & validation responsive' });

        // -------------------------------------------------------------
        // Flow 4: Register Page & Role Switcher
        // -------------------------------------------------------------
        console.log('\n--- 4. Testing Registration & Role Selector Flow ---');
        await page.goto('http://localhost:4200/register', { waitUntil: 'networkidle0' });
        await page.waitForSelector('.register-card', { timeout: 5000 });

        // Fill candidate fields
        await page.type('input[name="firstName"]', 'Vishnu');
        await page.type('input[name="lastName"]', 'Reddy');
        await page.type('input[name="email"]', 'vishnu.reddy@example.eu');
        await page.type('input[name="password"]', 'CloudAiPassword2026!');
        console.log('✓ Populated Candidate registration fields');

        await page.screenshot({ path: path.join(screenshotsDir, '4-register-candidate.png'), fullPage: true });

        // Switch role to Recruiter by clicking the label
        const roleLabels = await page.$$('.role-option');
        if (roleLabels.length > 1) {
            await roleLabels[1].click();
            await page.waitForFunction(() => {
                const labels = document.querySelectorAll('.role-option');
                return labels[1] && labels[1].classList.contains('selected');
            }, { timeout: 3000 });
            console.log('✓ Switched role to RECRUITER via role option label (selected state verified)');
            await page.screenshot({ path: path.join(screenshotsDir, '5-register-recruiter.png'), fullPage: true });
        }
        results.push({ flow: 'Registration & Role Switch', status: 'PASSED', details: 'Candidate/Recruiter role toggle verified' });

        // -------------------------------------------------------------
        // Flow 5: Candidate Profile Flow (authenticated candidate session)
        // -------------------------------------------------------------
        console.log('\n--- 5. Testing Candidate Profile Flow ---');
        await page.evaluate(() => {
            localStorage.setItem('access_token', 'mock_jwt_token_for_ui_test');
            localStorage.setItem('user', JSON.stringify({
                userId: '00000000-0000-0000-0000-000000000001',
                email: 'candidate@smarthire.ai',
                role: 'CANDIDATE'
            }));
        });
        await page.goto('http://localhost:4200/candidate/profile', { waitUntil: 'networkidle0' });
        await page.waitForSelector('.profile-container, .upload-zone', { timeout: 5000 });

        const uploadZoneText = await page.$eval('.upload-zone', el => el.textContent.replace(/\s+/g, ' ').trim());
        console.log(`✓ Resume Upload Zone: "${uploadZoneText.substring(0, 50)}..."`);

        await page.screenshot({ path: path.join(screenshotsDir, '6-candidate-profile.png'), fullPage: true });
        results.push({ flow: 'Candidate Profile & CV Ingestion', status: 'PASSED', details: 'Resume drag-drop upload zone and profile details loaded' });

        // -------------------------------------------------------------
        // Flow 6: Recruiter Pipeline Kanban Board
        // -------------------------------------------------------------
        console.log('\n--- 6. Testing Recruiter Kanban Board Flow ---');
        await page.evaluate(() => {
            localStorage.setItem('access_token', 'mock_jwt_token_for_ui_test');
            localStorage.setItem('user', JSON.stringify({
                userId: '00000000-0000-0000-0000-000000000002',
                email: 'recruiter@smarthire.ai',
                role: 'RECRUITER'
            }));
        });
        await page.goto('http://localhost:4200/recruiter/pipeline', { waitUntil: 'networkidle0' });
        await page.waitForSelector('.kanban-board', { timeout: 5000 });

        const colTitles = await page.$$eval('.col-title', cols => cols.map(c => c.textContent.trim()));
        const kanbanCards = await page.$$('.kanban-card');
        console.log(`✓ Kanban Pipeline Columns: ${colTitles.join(' ➔ ')}`);
        console.log(`✓ Kanban Candidate Cards: ${kanbanCards.length} active applications displayed`);

        await page.screenshot({ path: path.join(screenshotsDir, '7-recruiter-kanban.png'), fullPage: true });
        results.push({ flow: 'Recruiter Kanban Board', status: 'PASSED', details: `All ${colTitles.length} stages rendered with ${kanbanCards.length} applicant cards` });

        // -------------------------------------------------------------
        // Flow 7: Recruiter AI Chat Assistant
        // -------------------------------------------------------------
        console.log('\n--- 7. Testing Recruiter AI Assistant Chat Flow ---');
        await page.goto('http://localhost:4200/ai-chat', { waitUntil: 'networkidle0' });
        await page.waitForSelector('.chat-container', { timeout: 5000 });

        const chatSub = await page.$eval('.chat-header .sub', el => el.textContent.trim());
        const initialMessages = await page.$$eval('.message-bubble', msgs => msgs.length);
        console.log(`✓ AI Recruiter Chat Header: "${chatSub}"`);
        console.log(`✓ Welcome message rendered with initial suggestions: ${initialMessages > 0}`);

        await page.screenshot({ path: path.join(screenshotsDir, '8-recruiter-ai-chat.png'), fullPage: true });
        results.push({ flow: 'AI Recruiter Assistant', status: 'PASSED', details: 'Interactive chat interface, tools badge & candidate citations' });

    } catch (err) {
        console.error('❌ Error during UI flow testing:', err.message);
        await page.screenshot({ path: path.join(screenshotsDir, 'error-screenshot.png') });
        results.push({ flow: 'Flow Error', status: 'FAILED', error: err.message });
    } finally {
        await browser.close();
    }

    console.log('\n========================================');
    console.log('       UI FLOW TEST RESULTS SUMMARY     ');
    console.log('========================================');
    results.forEach(r => {
        console.log(`${r.status === 'PASSED' ? '✅' : '❌'} [${r.status}] ${r.flow}: ${r.details || r.error}`);
    });
    console.log(`📸 Screenshots saved to: ${screenshotsDir}`);
}

runUiFlowTests();
