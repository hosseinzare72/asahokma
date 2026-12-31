/**
 * ASA HOKM — Offline AI (5 levels). Uses ONLY public information:
 * own hand + played cards + hand sizes + inferred suit voids from the public trick history.
 * It never reads opponents' hands. Online, the server sends each seat only its publicStateFor().
 */
import { parseCard, SUIT_BY_ID, HokmGame, trickWinnerSeat, mulberry32, seedFromString } from "./engine.js";

export const AI_LEVELS = [
  { id: 0, key: "beginner", fa: "مبتدی", randomRate: 0.75, sims: 0 },
  { id: 1, key: "normal", fa: "معمولی", randomRate: 0.25, sims: 0 },
  { id: 2, key: "pro", fa: "حرفه‌ای", randomRate: 0.08, sims: 0 },
  { id: 3, key: "master", fa: "استاد", randomRate: 0.02, sims: 0 },
  { id: 4, key: "elite", fa: "نخبه", randomRate: 0, sims: 36 },
];

function publicPlayedCards(pub) {
  const played = new Set();
  for (const t of pub.tricks || []) for (const p of t.plays) played.add(p.cardId);
  if (pub.currentTrick) for (const p of pub.currentTrick.plays) played.add(p.cardId);
  return played;
}
/** Suits each seat has proven void in (did not follow led suit in a completed trick). */
function inferredVoids(pub) {
  const voids = [new Set(), new Set(), new Set(), new Set()];
  for (const t of pub.tricks || []) {
    for (const p of t.plays) {
      if (parseCard(p.cardId).suit !== t.ledSuit) voids[p.seat].add(t.ledSuit);
    }
  }
  return voids;
}
function handStrength(cards, trump) {
  let s = 0;
  for (const c of cards) { const p = parseCard(c); s += p.value; if (p.suit === trump) s += 18; if (p.value === 14) s += 10; }
  return s;
}

/** Heuristic score for playing `cardId` from `seat`. Higher is better. */
function scoreMove(pub, seat, cardId, level) {
  const trump = pub.trumpSuit;
  const card = parseCard(cardId);
  const hand = pub.hands[seat];
  const plays = pub.currentTrick?.plays || [];
  const suitCounts = {};
  for (const c of hand) suitCounts[parseCard(c).suit] = (suitCounts[parseCard(c).suit] || 0) + 1;
  let score = -card.value * 0.15; // gently prefer saving high cards unless winning matters

  if (plays.length === 0) {
    // Leading: establish a strong suit; optionally draw trump with a trump-heavy hand (master+).
    const strongInSuit = hand.filter((c) => parseCard(c).suit === card.suit).reduce((a, c) => a + parseCard(c).value, 0);
    score += strongInSuit * 0.35 + suitCounts[card.suit] * 2.2;
    if (card.value === 14) score += 9;
    if (card.value === 13) score += 5;
    if (card.suit === trump) {
      const trumpCount = suitCounts[trump] || 0;
      score += level >= 3 ? trumpCount * 4 - (14 - card.value) : -14; // pro+ draws trump only with length
    } else {
      score += level >= 2 ? 6 : 2;
    }
    if (card.value <= 5 && suitCounts[card.suit] === 1) score -= 8; // don't waste a singleton lead
    return score;
  }

  const ledSuit = parseCard(plays[0].cardId).suit;
  const currentWinner = trickWinnerSeat(plays, trump);
  const partnerWinning = currentWinner % 2 === seat % 2;
  const trickIndex = (pub.tricks?.length || 0);
  const lateTrick = trickIndex >= 9;
  const testPlays = [...plays, { seat, cardId }];
  const wouldWin = trickWinnerSeat(testPlays, trump) === seat;

  if (partnerWinning) {
    // Play low, dispose from short suits, never trump unnecessarily.
    score -= card.value * 0.5;
    if (card.suit === trump) score -= 30;
    if (card.suit !== ledSuit) score += (4 - (suitCounts[card.suit] || 0)) * 2;
    return score;
  }
  if (wouldWin) {
    score += 42 + (lateTrick ? 14 : 0);
    if (card.suit === trump && ledSuit !== trump) score -= 10; // prefer winning in-suit cheaply
    score -= card.value * 0.9; // cheapest winner
    // Kut danger: opponents have won nothing and this is late — winning a trick is vital.
    const counts = [0, 0];
    for (const t of pub.tricks || []) counts[t.winnerTeam]++;
    if (counts[1 - (seat % 2)] === 0 && trickIndex >= 5) score += 25;
    return score;
  }
  // Cannot win this trick: discard safely.
  score -= card.value * 0.45;
  if (card.suit === trump) score -= 34; // never waste trump on a lost trick
  if (card.suit !== ledSuit) score += (4 - (suitCounts[card.suit] || 0)) * 2.4; // shed short suits
  if (card.value === 14 && card.suit !== trump) score -= 12; // keep off-suit aces late-game value judged by level
  return score;
}

function heuristicChoose(pub, seat, legal, level) {
  let best = legal[0], bestScore = -Infinity;
  for (const c of legal) {
    const s = scoreMove(pub, seat, c, level);
    if (s > bestScore) { bestScore = s; best = c; }
  }
  return best;
}

/** Elite: Monte-Carlo over hidden hands sampled consistently with public info only. */
function eliteChoose(pub, seat, legal, rng) {
  const played = publicPlayedCards(pub);
  const own = new Set(pub.hands[seat]);
  const all = [];
  for (const suit of ["S", "H", "D", "C"]) for (const r of ["2","3","4","5","6","7","8","9","10","J","Q","K","A"]) all.push(`${r}${suit}`);
  let unknown = all.filter((c) => !own.has(c) && !played.has(c));
  // Respect known hand sizes; early game undealt cards also exist during trump phase only (not here).
  const sizes = pub.handCounts.map((n, i) => (i === seat ? 0 : n));
  const voids = inferredVoids(pub);
  const totalUnknown = unknown.length;
  const inPlayCount = sizes.reduce((a, b) => a + b, 0);
  const sims = inPlayCount > 24 ? 14 : 36;
  const wins = new Map(legal.map((c) => [c, 0]));
  for (let sim = 0; sim < sims; sim++) {
    // sample hidden hands respecting voids where possible
    let pool = [...unknown];
    const sampled = [[], [], [], []];
    sampled[seat] = [...pub.hands[seat]];
    let ok = true;
    const order = [0, 1, 2, 3].filter((i) => i !== seat);
    for (const s of order) {
      let need = sizes[s];
      const allowed = pool.filter((c) => !voids[s].has(parseCard(c).suit));
      const disallowed = pool.filter((c) => voids[s].has(parseCard(c).suit));
      // take from allowed first
      const shuffledAllowed = shuffleLite(allowed, rng);
      const take = shuffledAllowed.slice(0, need);
      sampled[s].push(...take);
      pool = pool.filter((c) => !take.includes(c));
      need -= take.length;
      if (need > 0) {
        const rest = pool.slice(0, need);
        sampled[s].push(...rest); pool = pool.filter((c) => !rest.includes(c));
      }
    }
    if (!ok) continue;
    for (const cand of legal) {
      const state = JSON.parse(JSON.stringify(pub));
      state.hands = sampled.map((h) => [...h]);
      state.phase = "playing";
      state.undealt = pool; // leftover stays undealt (should be none mid-trick play)
      const g = HokmGame.fromState(state);
      try {
        g.playCard(seat, cand);
        // rollout with pro heuristic for everyone
        let guard = 0;
        while (g.state.phase === "playing" && guard++ < 60) {
          const cur = g.state.currentPlayer;
          const pub2 = publicStateForSim(g.state, cur);
          const lm = g.legalMoves(cur);
          g.playCard(cur, heuristicChoose(pub2, cur, lm, 2));
        }
        const myTeam = seat % 2;
        const res = g.state.lastHandResult;
        const teamTricks = res ? res.tricks[myTeam] : 0;
        const winnerTeam = g.state.winnerTeam ?? (res ? res.winnerTeam : null);
        const value = winnerTeam === myTeam ? 2 : 0;
        wins.set(cand, wins.get(cand) + value + teamTricks * 0.01);
      } catch { /* inconsistent sample; skip */ }
    }
  }
  let best = legal[0], bestV = -Infinity;
  for (const c of legal) { const v = wins.get(c) || 0; if (v > bestV) { bestV = v; best = c; } }
  return best;
}
function publicStateForSim(state, seat) {
  return {
    ...state,
    hands: state.hands.map((h, i) => (i === seat ? [...h] : [])),
    handCounts: state.hands.map((h) => h.length),
  };
}
function shuffleLite(arr, rng) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(rng() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; }
  return a;
}

/**
 * Main entry. `pub` MUST be a public state (own hand only) — see HokmGame.publicStateFor(seat).
 * `rng` is injected for determinism in tests.
 */
export function chooseCard(pub, seat, level = 1, rng = Math.random) {
  const lv = AI_LEVELS[level] || AI_LEVELS[1];
  const legal = legalFromPublic(pub, seat);
  if (!legal.length) return null;
  if (legal.length === 1) return legal[0];
  if (level === 4) return eliteChoose(pub, seat, legal, rng);
  if (rng() < lv.randomRate) return legal[Math.floor(rng() * legal.length)];
  // Add decision noise inversely proportional to level.
  const noise = [8, 5, 2.2, 0.9][Math.min(level, 3)] ?? 2;
  let best = legal[0], bestScore = -Infinity;
  for (const c of legal) {
    // Master counts played cards: discourage spending cards whose suit is nearly exhausted-safe etc.
    let s = scoreMove(pub, seat, c, level) + (rng() * 2 - 1) * noise;
    if (level >= 3) s += masterAdjustment(pub, seat, c);
    if (s > bestScore) { bestScore = s; best = c; }
  }
  return best;
}

function masterAdjustment(pub, seat, cardId) {
  const card = parseCard(cardId);
  const played = publicPlayedCards(pub);
  let remainingInSuit = 0;
  for (const s of ["S", "H", "D", "C"]) for (const r of ["2","3","4","5","6","7","8","9","10","J","Q","K","A"]) {
    const id = `${r}${s}`;
    if (s === card.suit && !played.has(id) && !pub.hands[seat].includes(id)) remainingInSuit++;
  }
  let adj = 0;
  const plays = pub.currentTrick?.plays || [];
  if (plays.length) {
    // If the current winning card is the last danger in its suit, don't overpay to beat it.
    const winnerSeat = trickWinnerSeat(plays, pub.trumpSuit);
    const winCard = parseCard(plays.find((p) => p.seat === winnerSeat).cardId);
    if (winCard.suit === card.suit && remainingInSuit === 0 && card.value > winCard.value) adj -= 6;
    // Preserve the last trump unless it wins a late trick.
    const myTrumps = pub.hands[seat].filter((c) => parseCard(c).suit === pub.trumpSuit).length;
    if (card.suit === pub.trumpSuit && myTrumps === 1 && (pub.tricks?.length || 0) < 9) adj -= 10;
  } else {
    // Lead suits where opponents are known void only with trump... prefer suits opponents still hold (safer cashing).
    const voids = inferredVoids(pub);
    const opponentsVoid = [0, 1, 2, 3].filter((i) => i !== seat && i % 2 !== seat % 2 && voids[i].has(card.suit)).length;
    adj -= opponentsVoid * 4;
  }
  return adj;
}

export function legalFromPublic(pub, seat) {
  const hand = pub.hands[seat] || [];
  const plays = pub.currentTrick?.plays || [];
  if (!plays.length) return [...hand];
  const led = parseCard(plays[0].cardId).suit;
  const follow = hand.filter((c) => parseCard(c).suit === led);
  return follow.length ? follow : [...hand];
}

/** Trump selection from the initial 5 cards. */
export function chooseTrump(pub, seat, level = 1, rng = Math.random) {
  const hand = pub.hands[seat];
  const suits = [...new Set(hand.map((c) => parseCard(c).suit))];
  if (!suits.length) return null;
  const lv = AI_LEVELS[level] || AI_LEVELS[1];
  if (level === 0 && rng() < 0.6) return suits[Math.floor(rng() * suits.length)];
  let best = suits[0], bestScore = -Infinity;
  for (const s of suits) {
    const inSuit = hand.filter((c) => parseCard(c).suit === s);
    let score = inSuit.length * 14 + inSuit.reduce((a, c) => a + parseCard(c).value, 0);
    if (inSuit.some((c) => parseCard(c).value === 14)) score += 9;
    if (inSuit.some((c) => parseCard(c).value === 13)) score += 5;
    score += (rng() * 2 - 1) * [16, 9, 4, 1.5, 0.5][level];
    if (score > bestScore) { bestScore = score; best = s; }
  }
  return best;
}
export { handStrength, seedFromString, mulberry32 };
