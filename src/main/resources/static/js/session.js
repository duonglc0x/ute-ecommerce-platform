// Keep guest data and discard the signed-in user's checkout drafts on every exit path.
export function clearAccountStorage() {
    const id = sessionStorage.getItem('ute-user-id');
    for (const key of Object.keys(sessionStorage)) {
        if (key.startsWith('ute-shop:' + id + ':')) sessionStorage.removeItem(key);
    }
    sessionStorage.removeItem('ute-access');
    sessionStorage.removeItem('ute-user-id');
    sessionStorage.removeItem('ute-merge');
}
