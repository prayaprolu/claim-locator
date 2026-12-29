#!/usr/bin/env node
// CDK app entry point. Author: Sai Pranava Rayaprolu
import * as fs from "node:fs";
import * as path from "node:path";
import * as cdk from "aws-cdk-lib";
import { ClaimLocatorStack } from "../lib/claim-locator-stack";

const app = new cdk.App();
const ctx = (key: string): string | undefined => app.node.tryGetContext(key);

// Sydney by default: closest region where every service used here is generally available;
// pass -c region=ap-southeast-6 to run in the Auckland region once it is enabled for the account.
const region = ctx("region") ?? process.env.CDK_DEFAULT_REGION ?? "ap-southeast-2";

const alertEmail = ctx("alertEmail");
if (!alertEmail || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(alertEmail)) {
  throw new Error("Pass your alert email: npx cdk deploy -c alertEmail=you@example.com");
}

const addressFile = path.resolve(ctx("addressFile") ?? "../data/addresses-import.csv.gz");
const lambdaJar = path.resolve("../backend/target/claim-locator-lambda.jar");
const siteDir = path.resolve("../frontend/dist");
for (const [what, file, how] of [
  ["Address import file", addressFile, "see README: 'Prepare address data'"],
  ["Lambda jar", lambdaJar, "cd backend && mvn package"],
  ["Front end build", siteDir, "cd frontend && npm run build"],
]) {
  if (!fs.existsSync(file)) throw new Error(`${what} not found at ${file} (${how})`);
}

const stack = new ClaimLocatorStack(app, "ClaimLocator", {
  env: { account: process.env.CDK_DEFAULT_ACCOUNT, region },
  description: "Claim location and repairer matching service",
  alertEmail,
  addressFile,
  lambdaJar,
  siteDir,
  siteHandlerDir: path.resolve("site"),
  tieBreakPolicy: ctx("tieBreakPolicy") ?? "NEAREST_REPAIRER",
  monthlyBudgetUsd: Number(ctx("monthlyBudgetUsd") ?? 5),
});
cdk.Tags.of(stack).add("project", "claim-locator");
cdk.Tags.of(stack).add("owner", "Sai Pranava Rayaprolu");
