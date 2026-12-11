import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const component = readFileSync('components/OwnerEntitlements.tsx', 'utf8');
assert.match(component, /api\.getPublicPlans\(\)/);
assert.match(component, /JSON\.stringify\(catalog, null, 2\)/);
assert.doesNotMatch(component, /@\/lib\/(plans|features)/);
console.log('Owner entitlement view uses the live backend plan catalog for its copyable snapshot.');
