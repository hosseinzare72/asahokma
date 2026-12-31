/**
 * ASA HOKM — Core Rules Engine (v1)
 * Independent from UI, network and rendering. Pure, deterministic given a seed.
 * Authoritative ruleset v1 is documented in documentation/03-RULES.md.
 * This file is plain ESM JavaScript so it can run identically in:
 *  - the browser playable client
 *  - the Node.js backend (server is source of truth online)
 *  - Node test suite (testing/)
 * A Kotlin port for Android must pass the same test vectors (see 02-ARCHITECTURE.md).
 */

export const SUITS = [
  { id: "S", symbol: "♠", en: "spades", fa: "پیک", red: false },
  { id: "H", symbol: "♥", en: "hearts", fa: "دل", red: true },
  { id: "D", symbol: "♦", en: "diamonds", fa: "خشت", red: true },
  { id: "C", symbol: "♣", en: "clubs", fa: "گشنیز", red: false },
];
export const SUIT_BY_ID = Object.fromEntries(SUITS.map((s) => [s.id, s]));
export const RANKS = ["2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A"];
export const RANK_VALUE = Object.fromEntries(RANKS.map((r, i) => [r, i + 2])); // A=14 highest

export function parseCard(cardId) {
  const suit = cardId.slice(-1);
  const rank = cardId.slice(0, -1);
  return { id: cardId, rank, suit, value: RANK_VALUE[rank], red: SUIT_BY_ID[suit].red };
}
export function createDeck() {
  const deck = [];
  for (const s of SUITS) for (const r of RANKS) deck.push(`${r}${s.id}`);
  return deck;
}
export function mulberry32(seed) {
  let a = seed >>> 0;
  return function () {
    a |= 0; a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
export function seedFromString(str) {
  let h = 2166136261 >>> 0;
  for (let i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); }
  return h >>> 0;
}
export function shuffle(deck, rng) {
  const a = [...deck];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(rng() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

export const DEFAULT_RULES = Object.freeze({
  targetScore: 7,
  scoring: { normal: 1, kutByHakemTeam: 2, kutAgainstHakemTeam: 3 },
  hakemRotation: "nextPlayer", // "nextPlayer" | "winnerTeam"
  firstHakem: "random", // or fixed seat index via config.firstHakemSeat
  hakemLeadsFirstTrick: true,
});

export class HokmError extends Error {
  constructor(code, message) { super(message); this.code = code; }
}

export function sortHand(cards, trumpSuit) {
  const suitOrder = trumpSuit ? [trumpSuit, ...SUITS.map((s) => s.id).filter((x) => x !== trumpSuit)] : SUITS.map((s) => s.id);
  return [...cards].sort((a, b) => {
    const pa = parseCard(a), pb = parseCard(b);
    const d = suitOrder.indexOf(pa.suit) - suitOrder.indexOf(pb.suit);
    return d !== 0 ? d : pb.value - pa.value;
  });
}

/** Winner seat of a completed/in-progress trick. plays: [{seat, cardId}] in play order. */
export function trickWinnerSeat(plays, trumpSuit) {
  if (!plays.length) return null;
  const ledSuit = parseCard(plays[0].cardId).suit;
  let best = plays[0];
  for (const p of plays.slice(1)) {
    const card = parseCard(p.cardId), bestCard = parseCard(best.cardId);
    const cardTrump = card.suit === trumpSuit, bestTrump = bestCard.suit === trumpSuit;
    if (cardTrump && !bestTrump) { best = p; continue; }
    if (!cardTrump && bestTrump) continue;
    if (cardTrump && bestTrump) { if (card.value > bestCard.value) best = p; continue; }
    if (card.suit === ledSuit && bestCard.suit !== ledSuit) { best = p; continue; }
    if (card.suit === ledSuit && bestCard.suit === ledSuit && card.value > bestCard.value) best = p;
  }
  return best.seat;
}

export class HokmGame {
  /**
   * config: { rules?: {...}, players: [{id,name,isHuman,aiLevel}], matchId? }
   * players order is seat order 0..3. Teams: seat%2 (0&2 vs 1&3) — partners face each other.
   */
  constructor(config = {}) {
    this.rules = { ...DEFAULT_RULES, ...(config.rules || {}), scoring: { ...DEFAULT_RULES.scoring, ...((config.rules || {}).scoring || {}) } };
    this.players = config.players || [
      { id: "p0", name: "بازیکن ۱", isHuman: true },
      { id: "p1", name: "کامپیوتر ۱", isAI: true },
      { id: "p2", name: "کامپیوتر ۲", isAI: true },
      { id: "p3", name: "کامپیوتر ۳", isAI: true },
    ];
    this.matchId = config.matchId || `match-${Date.now()}`;
    this.state = null;
  }

  startMatch(seedString) {
    const rng = mulberry32(seedFromString(String(seedString ?? Math.random())));
    let hakem = 0;
    if (typeof this.rules.firstHakemSeat === "number") hakem = this.rules.firstHakemSeat;
    else if (this.rules.firstHakem === "random") hakem = Math.floor(rng() * 4);
    this.state = {
      version: 1,
      matchId: this.matchId,
      phase: "trump_selection",
      rules: this.rules,
      players: this.players,
      hakemIndex: hakem,
      trumpSuit: null,
      handNumber: 1,
      scores: [0, 0],
      hands: [[], [], [], []],
      undealt: [],
      currentTrick: null,
      tricks: [],
      currentPlayer: null,
      seed: String(seedString ?? ""),
      handSeed: null,
      history: [],
      lastHandResult: null,
      winnerTeam: null,
    };
    this._dealHand(rng, seedString);
    return this.state;
  }

  _dealHand(rng, baseSeed) {
    const st = this.state;
    const handSeed = `${baseSeed ?? st.seed}#hand${st.handNumber}`;
    st.handSeed = handSeed;
    const deck = shuffle(createDeck(), mulberry32(seedFromString(handSeed)));
    st.undealt = deck;
    st.hands = [[], [], [], []];
    st.tricks = [];
    st.currentTrick = null;
    st.trumpSuit = null;
    st.phase = "trump_selection";
    st.currentPlayer = st.hakemIndex;
    // First round: 5 cards to each, dealt one-by-one clockwise starting left of hakem.
    for (let round = 0; round < 5; round++) {
      for (let k = 1; k <= 4; k++) {
        const seat = (st.hakemIndex + k) % 4;
        st.hands[seat].push(st.undealt.pop());
      }
    }
    st.history.push({ type: "hand_started", handNumber: st.handNumber, hakemIndex: st.hakemIndex });
  }

  selectTrump(seat, suitId) {
    const st = this.state;
    if (!st || st.phase !== "trump_selection") throw new HokmError("WRONG_PHASE", "خال حکم فقط در مرحله انتخاب حکم قابل تعیین است");
    if (seat !== st.hakemIndex) throw new HokmError("NOT_HAKEM", "فقط حاکم می‌تواند خال حکم را انتخاب کند");
    if (!SUIT_BY_ID[suitId]) throw new HokmError("BAD_SUIT", "خال نامعتبر است");
    if (!st.hands[seat].some((c) => parseCard(c).suit === suitId)) throw new HokmError("SUIT_NOT_IN_HAND", "حاکم باید خالی را انتخاب کند که در پنج کارت اولش دارد");
    st.trumpSuit = suitId;
    st.history.push({ type: "trump_selected", seat, suit: suitId });
    // Deal the remaining 8 cards to each, continuing the same clockwise order.
    while (st.undealt.length) {
      for (let k = 1; k <= 4 && st.undealt.length; k++) {
        const s = (st.hakemIndex + k) % 4;
        st.hands[s].push(st.undealt.pop());
      }
    }
    st.hands = st.hands.map((h) => sortHand(h, suitId));
    st.phase = "playing";
    st.currentTrick = { leader: st.hakemIndex, plays: [] };
    st.currentPlayer = st.hakemIndex;
    st.history.push({ type: "dealt", trumpSuit: suitId });
    return st;
  }

  legalMoves(seat) {
    const st = this.state;
    if (!st || st.phase !== "playing" || !st.currentTrick) return [];
    const hand = st.hands[seat];
    if (st.currentTrick.plays.length === 0) return [...hand];
    const ledSuit = parseCard(st.currentTrick.plays[0].cardId).suit;
    const follow = hand.filter((c) => parseCard(c).suit === ledSuit);
    return follow.length ? follow : [...hand];
  }

  playCard(seat, cardId) {
    const st = this.state;
    if (!st || st.phase !== "playing") throw new HokmError("WRONG_PHASE", "بازی در این مرحله انجام نمی‌شود");
    if (seat !== st.currentPlayer) throw new HokmError("NOT_YOUR_TURN", "نوبت این بازیکن نیست");
    const hand = st.hands[seat];
    if (!hand.includes(cardId)) throw new HokmError("CARD_NOT_IN_HAND", "این کارت در دست بازیکن نیست");
    if (!this.legalMoves(seat).includes(cardId)) throw new HokmError("MUST_FOLLOW_SUIT", "باید از خال خواسته‌شده پیروی شود");
    hand.splice(hand.indexOf(cardId), 1);
    st.currentTrick.plays.push({ seat, cardId });
    st.history.push({ type: "card_played", seat, cardId, trickIndex: st.tricks.length });
    if (st.currentTrick.plays.length === 4) {
      const winnerSeat = trickWinnerSeat(st.currentTrick.plays, st.trumpSuit);
      const winnerTeam = winnerSeat % 2;
      st.tricks.push({ plays: [...st.currentTrick.plays], winnerSeat, winnerTeam, ledSuit: parseCard(st.currentTrick.plays[0].cardId).suit });
      st.history.push({ type: "trick_completed", winnerSeat, winnerTeam, trickIndex: st.tricks.length - 1 });
      if (st.tricks.length === 13) {
        this._finishHand();
      } else {
        st.currentTrick = { leader: winnerSeat, plays: [] };
        st.currentPlayer = winnerSeat;
      }
    } else {
      st.currentPlayer = (seat + 1) % 4;
    }
    return st;
  }

  _finishHand() {
    const st = this.state;
    const counts = [0, 0];
    for (const t of st.tricks) counts[t.winnerTeam]++;
    const winnerTeam = counts[0] > counts[1] ? 0 : 1;
    const hakemTeam = st.hakemIndex % 2;
    const loserTricks = counts[1 - winnerTeam];
    let points = this.rules.scoring.normal;
    let kind = "normal";
    if (loserTricks === 0) {
      kind = winnerTeam === hakemTeam ? "kut_hakem" : "kut_against_hakem";
      points = winnerTeam === hakemTeam ? this.rules.scoring.kutByHakemTeam : this.rules.scoring.kutAgainstHakemTeam;
    }
    st.scores[winnerTeam] += points;
    st.lastHandResult = { winnerTeam, points, kind, tricks: counts, hakemIndex: st.hakemIndex, trumpSuit: st.trumpSuit };
    st.history.push({ type: "hand_completed", ...st.lastHandResult });
    st.currentTrick = null;
    st.currentPlayer = null;
    if (st.scores[winnerTeam] >= this.rules.targetScore) {
      st.phase = "match_complete";
      st.winnerTeam = winnerTeam;
    } else {
      st.phase = "hand_complete";
    }
  }

  nextHand(newSeedString) {
    const st = this.state;
    if (!st || st.phase !== "hand_complete") throw new HokmError("WRONG_PHASE", "دست بعدی فقط پس از پایان دست قبلی شروع می‌شود");
    const prevHakem = st.hakemIndex;
    const lastWinnerTeam = st.lastHandResult.winnerTeam;
    if (this.rules.hakemRotation === "winnerTeam") {
      // Hakem passes to the winning team's hakem seat, or stays if that team held it.
      const hakemTeam = prevHakem % 2;
      st.hakemIndex = lastWinnerTeam === hakemTeam ? prevHakem : (prevHakem + 1) % 4;
    } else {
      st.hakemIndex = (prevHakem + 1) % 4;
    }
    st.handNumber++;
    st.lastHandResult = null;
    this._dealHand(mulberry32(seedFromString(String(newSeedString ?? st.seed))), newSeedString ?? st.seed);
    return st;
  }

  tricksWon() {
    const c = [0, 0];
    for (const t of this.state?.tricks || []) c[t.winnerTeam]++;
    return c;
  }

  /** State visible to one seat: own hand only, never other hands or undealt cards. */
  publicStateFor(seat) {
    const st = this.state;
    return {
      ...st,
      seed: undefined,
      handSeed: undefined,
      undealt: undefined,
      undealtCount: st.undealt.length,
      hands: st.hands.map((h, i) => (i === seat ? [...h] : [])),
      handCounts: st.hands.map((h) => h.length),
    };
  }

  serialize() { return JSON.parse(JSON.stringify(this.state)); }
  static fromState(state, players) {
    const g = new HokmGame({ rules: state.rules, players: players || state.players, matchId: state.matchId });
    g.state = JSON.parse(JSON.stringify(state));
    return g;
  }
}
