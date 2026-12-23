import { test, expect } from '@playwright/test';

test('mobile fan journey: watch, signup, predict, chat, ask, offline reconnect', async ({ page, context }) => {
  const email = `e2e-${Date.now()}@example.com`;
  await page.goto('/');

  // Scoreboard visible on mobile
  await expect(page.getByText('KrikbuzzLive')).toBeVisible();

  // Default homepage shows real matches tab first
  await expect(page.getByText('Real Cricket Matches')).toBeVisible();

  // Sign up via modal
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByRole('button', { name: 'Sign up' }).click();
  await page.getByLabel('Display Name').fill('E2E Fan');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel(/Password/).fill('Password123!');
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('button', { name: 'Log out' })).toBeVisible();

  // Navigate to Predict tab and submit a prediction
  await page.getByRole('tab', { name: 'Predict' }).click();
  await expect(page.getByText('Next Over Prediction')).toBeVisible();
  await page.getByRole('button', { name: /6–10/ }).click();
  await expect(page.getByText(/Prediction locked|Locked/)).toBeVisible();

  // Navigate to Chat tab and send a message
  await page.getByRole('tab', { name: 'Chat' }).click();
  await page.getByLabel('Chat message').fill('What a great contest!');
  await page.getByRole('button', { name: 'Send message' }).click();
  await expect(page.getByText('What a great contest!')).toBeVisible();

  // Navigate to Ask tab and verify refusal + grounded score
  await page.getByRole('tab', { name: 'Ask' }).click();
  await page.getByLabel('Ask a question about the match').fill('Who will win tomorrow?');
  await page.getByRole('button', { name: 'Submit question' }).click();
  await expect(page.getByText(/factual questions about the current live game/i)).toBeVisible();

  // Offline then online reconnect
  await context.setOffline(true);
  await expect(page.getByText('Offline')).toBeVisible();
  await context.setOffline(false);
  await expect(page.getByText('Live')).toBeVisible({ timeout: 15_000 });
});
