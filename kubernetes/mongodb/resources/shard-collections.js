const collections = [
  ['pulsar_user_db.users', { _id: 'hashed' }],
  ['pulsar_event_db.events', { _id: 'hashed' }],
  ['pulsar_booking_db.bookings', { userId: 'hashed' }],
];

const sharded = new Set(
  db.getSiblingDB('config').collections.find({}, { _id: 1 }).toArray().map(({ _id }) => _id),
);

for (const [namespace, key] of collections) {
  if (!sharded.has(namespace)) {
    assert.commandWorked(sh.shardCollection(namespace, key));
  }
}

db.getSiblingDB('pulsar_user_db').users.createIndex({ email: 1 });
