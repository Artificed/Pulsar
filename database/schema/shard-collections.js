const collections = [
  { namespace: 'pulsar_user_db.users', key: { email: 1 }, unique: true },
  { namespace: 'pulsar_event_db.events', key: { _id: 'hashed' }, unique: false },
  { namespace: 'pulsar_booking_db.bookings', key: { userId: 'hashed' }, unique: false },
];

const sharded = new Map(
  db
    .getSiblingDB('config')
    .collections.find()
    .toArray()
    .map(({ _id, key, unique }) => [_id, { key, unique: Boolean(unique) }]),
);

for (const { namespace, key, unique } of collections) {
  const current = sharded.get(namespace);

  if (!current) {
    sh.shardCollection(namespace, key, unique);
  } else if (EJSON.stringify(current) !== EJSON.stringify({ key, unique })) {
    throw new Error(
      `${namespace} is sharded on ${EJSON.stringify(current)} and not on ${EJSON.stringify({ key, unique })}. Export it, drop it, run this script again and import it.`,
    );
  }
}
