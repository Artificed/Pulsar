const collections = [
  { namespace: 'pulsar_user_db.users', key: { email: 1 }, unique: true },
  { namespace: 'pulsar_event_db.events', key: { _id: 'hashed' }, unique: false },
  { namespace: 'pulsar_booking_db.bookings', key: { userId: 'hashed' }, unique: false },
];

const sharded = new Set(
  db.getSiblingDB('config').collections.find({}, { _id: 1 }).toArray().map(({ _id }) => _id),
);

for (const { namespace, key, unique } of collections) {
  if (!sharded.has(namespace)) {
    sh.shardCollection(namespace, key, unique);
  }
}
