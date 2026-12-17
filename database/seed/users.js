db = db.getSiblingDB('pulsar_user_db');

const password = '$2a$10$py6GcMfLnOXGoMV3CBpRiuBGo9AsbKD0aaPn684fmXjrkWqKyh50y';

const users = [
  ['507f1f77bcf86cd799439001', 'Maya Orion', 'maya@example.com'],
  ['507f1f77bcf86cd799439002', 'Leo Vega', 'leo@example.com'],
  ['507f1f77bcf86cd799439003', 'Lyra Nova', 'lyra@example.com'],
  ['507f1f77bcf86cd799439004', 'Altair Reed', 'altair@example.com'],
  ['507f1f77bcf86cd799439005', 'Stella Quill', 'stella@example.com'],
];

db.users.createIndex({ email: 1 }, { unique: true });

db.users.insertMany(
  users.map(([id, username, email]) => ({
    _id: ObjectId(id),
    username,
    email,
    password,
    createdAt: new Date(),
    updatedAt: new Date(),
  })),
);
