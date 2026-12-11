const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ADMIN_UID = "admin_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write calls or profiles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("calls").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").set({
      userId: ALICE_UID,
      callerName: "Test",
      phoneNumber: "09120000000",
      callType: "INCOMING",
      timestampMs: Date.now(),
      durationSeconds: 10,
      latitude: 35.6892,
      longitude: 51.3890,
      locationName: "Tehran",
      province: "Tehran",
      operatorName: "MCI",
      securityHash: "abcdef1234567890",
      starred: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, list, update (star), and delete call records; cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").set({
      userId: ALICE_UID,
      callerName: "دفتر مرکزی",
      phoneNumber: "02188776655",
      callType: "INCOMING",
      timestampMs: Date.now(),
      durationSeconds: 120,
      latitude: 35.6892,
      longitude: 51.3890,
      locationName: "تهران، ولیعصر",
      province: "تهران",
      operatorName: "مخابرات تهران",
      securityHash: "1234567890abcdef",
      starred: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("calls").get());

  // Partial update: toggle starred
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").update({
      starred: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field injection ("isVerified")
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_2").set({
      userId: ALICE_UID,
      callerName: "Ghost",
      phoneNumber: "09121112233",
      callType: "OUTGOING",
      timestampMs: Date.now(),
      durationSeconds: 30,
      latitude: 35.68,
      longitude: 51.38,
      locationName: "Tehran",
      province: "Tehran",
      operatorName: "MCI",
      securityHash: "1234567890abcdef",
      starred: false,
      isVerified: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user isolation: Bob cannot read or delete Alice's call
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("calls").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").delete());

  // Owner can delete
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").delete());
});

test("User profile prevents self-escalation of role unless verified admin email", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const spoofedAdminDb = testEnv.authenticatedContext(BOB_UID, { email: "pouyandh@gmail.com", email_verified: false }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "pouyandh@gmail.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice cannot create her profile as SUPER_ADMIN
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can create as VIEWER
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "VIEWER",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Spoofed unverified admin email cannot create SUPER_ADMIN or read Alice's profile
  await assertFails(
    spoofedAdminDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "pouyandh@gmail.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(spoofedAdminDb.collection("users").doc(ALICE_UID).get());

  // Verified admin can create SUPER_ADMIN and list users
  await assertSucceeds(
    realAdminDb.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      displayName: "Admin",
      email: "pouyandh@gmail.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(realAdminDb.collection("users").get());
});

test("Team member RBAC collection enforces owner isolation and valid bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("team_members").doc("m_1").set({
      userId: ALICE_UID,
      fullName: "نگار پیروز",
      username: "n_piroz",
      email: "n.piroz@callgeo.ir",
      phoneNumber: "09123334455",
      role: "FLEET_MANAGER",
      active: true,
      canExportExcel: true,
      canViewLiveMap: true,
      canManageUsers: false,
      canDeleteRecords: false,
      lastLat: 35.7,
      lastLng: 51.4,
      lastAddress: "تهران، ونک",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("team_members").doc("m_1").update({
      active: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("team_members").get());
});

test("Peer beacons allow opt-in two-way GPS lookup by exact phone, prevent enumeration and hijacking", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Unauthenticated cannot read or write peer beacons
  await assertFails(unauthDb.collection("peer_beacons").doc("09121112233").get());

  // Non-existent lookup succeeds cleanly as missing doc for signed-in user
  await assertSucceeds(bobDb.collection("peer_beacons").doc("09129999999").get());

  // Alice publishes her own beacon
  await assertSucceeds(
    aliceDb.collection("peer_beacons").doc("09121112233").set({
      ownerUid: ALICE_UID,
      phoneNumber: "09121112233",
      displayName: "Alice",
      latitude: 35.6892,
      longitude: 51.3890,
      address: "تهران، میدان آزادی",
      sharingEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can look up Alice's live GPS by exact phone number when sharingEnabled == true
  await assertSucceeds(bobDb.collection("peer_beacons").doc("09121112233").get());

  // Bob cannot list/scrape all beacons, nor overwrite/hijack Alice's beacon
  await assertFails(bobDb.collection("peer_beacons").get());
  await assertFails(
    bobDb.collection("peer_beacons").doc("09121112233").update({
      latitude: 30.0,
      longitude: 50.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice disables sharing -> Bob can no longer get Alice's beacon, Alice still can
  await assertSucceeds(
    aliceDb.collection("peer_beacons").doc("09121112233").update({
      sharingEnabled: false,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(bobDb.collection("peer_beacons").doc("09121112233").get());
  await assertSucceeds(aliceDb.collection("peer_beacons").doc("09121112233").get());
});

test("SOS emergency alerts allow sender delivery to registered guardian inbox and block unauthorized readers", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const guardianDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const attackerDb = testEnv.authenticatedContext("eve_999").firestore();
  const now = new Date(Date.now() - 1000);

  // Guardian registers phone beacon
  await assertSucceeds(
    guardianDb.collection("peer_beacons").doc("09127776655").set({
      ownerUid: BOB_UID,
      phoneNumber: "09127776655",
      displayName: "سرپرست",
      latitude: 35.70,
      longitude: 51.40,
      address: "تهران",
      sharingEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  const sosPayload = {
    senderUid: ALICE_UID,
    senderName: "کاربر در خطر",
    senderPhone: "09121112233",
    guardianPhone: "09127776655",
    latitude: 35.69,
    longitude: 51.39,
    address: "تهران، خیابان آزادی",
    speedKmh: 0,
    note: "هشدار فوری SOS با ثبت تصویر",
    photo1B64: "ZmFrZV9qcGVnX2Jhc2U2NA==",
    timestampMs: Date.now(),
    createdAt: now,
  };

  // Alice writes to her own archive and guardian inbox
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sos_alerts").doc("sos_1").set(sosPayload)
  );
  await assertSucceeds(
    aliceDb.collection("peer_beacons").doc("09127776655").collection("inbox_alerts").doc("sos_1").set(sosPayload)
  );

  // Guardian can list and delete received SOS alerts; third party attacker cannot
  await assertSucceeds(
    guardianDb.collection("peer_beacons").doc("09127776655").collection("inbox_alerts").get()
  );
  await assertFails(
    attackerDb.collection("peer_beacons").doc("09127776655").collection("inbox_alerts").get()
  );
  await assertFails(
    aliceDb.collection("peer_beacons").doc("09127776655").collection("inbox_alerts").get()
  );
  await assertSucceeds(
    guardianDb.collection("peer_beacons").doc("09127776655").collection("inbox_alerts").doc("sos_1").delete()
  );
});

