import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { renderRosterUI, isValidMatchResult, resolveHalUrl, loadRoster, transferCaptain } from './main.js';

describe('HATEOAS UI Contract Tests (ua.cdu.edu.fotius.fspm.valorant)', () => {
    beforeEach(() => {
        document.body.innerHTML = `
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
        `;
    });

    it('GIVEN Roster response WITH _links.lock_in THEN renders Lock In button in DOM', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { lock_in: { href: "/api/v1/rosters/r-101/lock", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const lockBtn = document.getElementById('lock-btn');
        expect(lockBtn).not.toBeNull();
        expect(lockBtn.textContent).toBe('LOCK IN ROSTER');
    });

    it("GIVEN null roster with reason 'unauthenticated' THEN shows Not Logged In prompt and pulses auth-box", () => {
        renderRosterUI(null, 'unauthenticated');
        const header = document.getElementById('roster-header');
        expect(header.textContent).toMatch(/Not Logged In/i);
        const gotoBtn = document.getElementById('goto-login-btn');
        expect(gotoBtn).not.toBeNull();
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
    });

    it("GIVEN null roster with reason 'error' THEN clears any pulse and shows no login prompt", () => {
        renderRosterUI(null, 'error');
        const header = document.getElementById('roster-header');
        expect(header.innerHTML).toBe('');
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN authenticated roster THEN clears auth-box pulse left over from a prior prompt', () => {
        renderRosterUI(null, 'unauthenticated');
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN ARCHIVED roster THEN renders UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "ARCHIVED", members: [],
            _links: { unarchive: { href: "/api/v1/rosters/r-101/unarchive", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).not.toBeNull();
        expect(unarchiveBtn.className).toContain('bg-blue-600');
    });

    it('GIVEN DRAFT roster THEN does NOT render UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).toBeUndefined();
    });

    it('GIVEN empty DRAFT roster (members: []) THEN renders 5 EMPTY slot placeholders', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        renderRosterUI(mockRoster);
        const grid = document.getElementById('agents-grid');
        expect(grid.innerHTML).toContain('SLOT #1 EMPTY');
        expect(grid.innerHTML).toContain('SLOT #5 EMPTY');
    });

    it('GIVEN roster response with MISSING members field (malformed) THEN does not crash and renders empty slots', () => {
        const malformedRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT",
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        expect(() => renderRosterUI(malformedRoster)).not.toThrow();
        expect(document.getElementById('agents-grid').innerHTML).toContain('SLOT #1 EMPTY');
    });
});

describe('Match submission result validation (no false success card)', () => {
    it('GIVEN a well-formed result THEN it is valid', () => {
        expect(isValidMatchResult({ matchId: 'm-1', deltaRR: 17, tierStatus: 'MAINTAINED' })).toBe(true);
    });

    it('GIVEN negative deltaRR THEN still valid', () => {
        expect(isValidMatchResult({ deltaRR: -12, tierStatus: 'DEMOTE' })).toBe(true);
    });

    it('GIVEN error body (no deltaRR/tierStatus) THEN invalid -> must NOT render green', () => {
        const errorBody = { _embedded: { errors: [{ message: 'Roster must be LOCKED' }] } };
        expect(isValidMatchResult(errorBody)).toBe(false);
    });

    it('GIVEN deltaRR missing or non-numeric THEN invalid', () => {
        expect(isValidMatchResult({ tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: 'not-a-number', tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: NaN, tierStatus: 'MAINTAINED' })).toBe(false);
    });

    it('GIVEN null/undefined body THEN invalid', () => {
        expect(isValidMatchResult(null)).toBe(false);
        expect(isValidMatchResult(undefined)).toBe(false);
        expect(isValidMatchResult({})).toBe(false);
    });
});

describe('resolveHalUrl (follow links, never rebuild routes)', () => {
    it('GIVEN an absolute cross-service href THEN used verbatim (frontend need not know the host)', () => {
        expect(resolveHalUrl('http://analytics.internal/api/v1/matches/submit'))
            .toBe('http://analytics.internal/api/v1/matches/submit');
        expect(resolveHalUrl('https://svc.gcp.example/submit'))
            .toBe('https://svc.gcp.example/submit');
    });

    it('GIVEN a service-relative href THEN prefixed with the roster service base', () => {
        const out = resolveHalUrl('/api/v1/rosters/r-101/lock');
        expect(out.endsWith('/api/v1/rosters/r-101/lock')).toBe(true);
        expect(out).not.toBe('/api/v1/rosters/r-101/lock'); // something was prefixed
    });
});

describe('Transfer Captain API scenarios (200, 400, 403, 409)', () => {
    const rosterBefore = {
        id: 'r-101', captainId: 'p-001', mapName: 'Ascent', status: 'DRAFT',
        members: [
            { slot: 1, playerId: 'p-001', agentKey: 'jett', roleType: 'CAPTAIN' },
            { slot: 2, playerId: 'p-002', agentKey: 'sova', roleType: 'PLAYER' }
        ],
        _links: { transfer_captain: { href: '/api/v1/rosters/r-101/captain', method: 'PUT' } }
    };

    const rosterAfter = {
        id: 'r-101', captainId: 'p-002', mapName: 'Ascent', status: 'DRAFT',
        members: [
            { slot: 1, playerId: 'p-001', agentKey: 'jett', roleType: 'PLAYER' },
            { slot: 2, playerId: 'p-002', agentKey: 'sova', roleType: 'CAPTAIN' }
        ],
        _links: {}
    };

    beforeEach(() => {
        localStorage.setItem('jwt_token', 'test-token');
        document.body.innerHTML = `
            <div id="auth-box"></div><div id="roster-header"></div>
            <div id="agents-grid"></div><div id="hateoas-actions"></div>
            <div id="match-result-card"></div>
        `;
    });

    afterEach(() => {
        vi.restoreAllMocks();
        localStorage.clear();
    });

    it('GIVEN 200 OK THEN transfers captain, performs Re-GET and hides Make Captain button', async () => {
        global.fetch = vi.fn()
            .mockResolvedValueOnce({ ok: true, json: async () => rosterBefore })
            .mockResolvedValueOnce({ ok: true, text: async () => '' })
            .mockResolvedValueOnce({ ok: true, json: async () => rosterAfter });

        await loadRoster();
        await transferCaptain('p-002');

        expect(global.fetch).toHaveBeenCalledTimes(3);
        expect(document.getElementById('agents-grid').textContent).not.toContain('Make Captain');
    });

    it('GIVEN 400 Bad Request THEN shows error message without Re-GET', async () => {
        global.fetch = vi.fn()
            .mockResolvedValueOnce({ ok: true, json: async () => rosterBefore })
            .mockResolvedValueOnce({ ok: false, status: 400, text: async () => '{"message":"Invalid player"}' });

        await loadRoster();
        await transferCaptain('p-001');

        expect(global.fetch).toHaveBeenCalledTimes(2);
        expect(document.getElementById('match-result-card').textContent).toContain('Invalid player');
    });

    it('GIVEN 403 Forbidden THEN shows error message without Re-GET', async () => {
        global.fetch = vi.fn()
            .mockResolvedValueOnce({ ok: true, json: async () => rosterBefore })
            .mockResolvedValueOnce({ ok: false, status: 403, text: async () => '{"message":"Only captain can transfer"}' });

        await loadRoster();
        await transferCaptain('p-002');

        expect(global.fetch).toHaveBeenCalledTimes(2);
        expect(document.getElementById('match-result-card').textContent).toContain('Only captain can transfer');
    });

    it('GIVEN 409 Conflict THEN shows error message without Re-GET', async () => {
        global.fetch = vi.fn()
            .mockResolvedValueOnce({ ok: true, json: async () => rosterBefore })
            .mockResolvedValueOnce({ ok: false, status: 409, text: async () => '{"message":"Roster is locked"}' });

        await loadRoster();
        await transferCaptain('p-002');

        expect(global.fetch).toHaveBeenCalledTimes(2);
        expect(document.getElementById('match-result-card').textContent).toContain('Roster is locked');
    });
});
