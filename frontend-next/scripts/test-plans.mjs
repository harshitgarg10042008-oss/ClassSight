import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync('../backend-spring/src/main/resources/plans.yml', 'utf8').replace(/\r\n/g, '\n');
assert.match(source, /^version:\s*1/m);
assert.match(source, /^currency:\s*INR/m);

const featureIds = new Set([...source.matchAll(/^  (FT\d{2}):/gm)].map((match) => match[1]));
assert.equal(featureIds.size, 20);

function planBlock(key) {
  const start = source.indexOf(`  ${key}:\n`);
  assert.notEqual(start, -1, `missing ${key} plan`);
  const bodyStart = start + `  ${key}:\n`.length;
  const tail = source.slice(bodyStart);
  const nextPlan = tail.search(/^  [a-z][a-z0-9_-]*:\s*$/m);
  return tail.slice(0, nextPlan < 0 ? undefined : nextPlan);
}

function includedFeatures(key) {
  const match = planBlock(key).match(/^\s+features:\s*\[([^\]]*)\]/m);
  assert.ok(match, `${key} must list its included features`);
  return match[1].split(',').map((feature) => feature.trim()).filter(Boolean);
}

function limit(key, name) {
  const block = planBlock(key).match(/^ {4}limits:\s*\n((?: {6}.+\n?)+)/m);
  assert.ok(block, `${key} must define limits`);
  const entry = block[1].match(new RegExp(`^ {6}${name}:\\s*(.+)$`, 'm'));
  assert.ok(entry, `${key} must define ${name}`);
  return entry[1].trim() === 'null' ? null : Number(entry[1]);
}

function priceIsUnconfigured(key) {
  return /^\s+prices:\s*\r?\n\s+monthly:\s*null\s*\r?\n\s+yearly:\s*null/m.test(planBlock(key));
}

const essential = includedFeatures('essential');
const pro = includedFeatures('pro');
const advanced = includedFeatures('advanced');
assert.ok(essential.every((id) => featureIds.has(id)));
assert.ok(pro.every((id) => featureIds.has(id)));
assert.ok(advanced.every((id) => featureIds.has(id)));
assert.ok(essential.includes('FT01'));
assert.ok(!essential.includes('FT11'));
assert.ok(pro.includes('FT11'));
assert.ok(pro.includes('FT13'));
assert.ok(advanced.includes('FT20'));
assert.equal(limit('essential', 'students'), 500);
assert.equal(limit('pro', 'monthlyCaptures'), 10000);
assert.equal(limit('advanced', 'students'), null);
assert.ok(['essential', 'pro', 'advanced'].every(priceIsUnconfigured));

console.log('Canonical plans.yml contract passed: 20 features, limits, entitlements, and unconfigured prices.');
