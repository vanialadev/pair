/** O que o app mostra sobre a conta: dados próprios e do par, se houver. */
export async function profileOf(db, userId) {
  const { rows } = await db.query(
    `SELECT u.name, u.email, u.invite_code, p.name AS partner_name
     FROM users u
     LEFT JOIN couple_members mine ON mine.user_id = u.id
     LEFT JOIN couple_members other ON other.couple_id = mine.couple_id AND other.user_id <> u.id
     LEFT JOIN users p ON p.id = other.user_id
     WHERE u.id = $1`,
    [userId],
  );
  const row = rows[0];
  return {
    name: row.name,
    email: row.email,
    inviteCode: row.invite_code,
    partner: row.partner_name === null ? null : { name: row.partner_name },
  };
}
