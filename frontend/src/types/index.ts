// Enums
export enum AccessLevel {
  VIEWER = 'VIEWER',
  USER = 'USER',
  CREATOR = 'CREATOR',
  ADMIN = 'ADMIN',
  SUPER = 'SUPER'
}

export enum RequestStatus {
  PENDING = 'PENDING',
  APPROVED = 'APPROVED',
  REJECTED = 'REJECTED'
}

export enum PollStatus {
  DRAFT = 'DRAFT',
  PUBLISHED = 'PUBLISHED',
  CLOSED = 'CLOSED',
  ARCHIVED = 'ARCHIVED'
}

export enum ScopeLevel {
  ZIP = 'ZIP',
  COUNTY = 'COUNTY',
  STATE = 'STATE',
  NATIONAL = 'NATIONAL'
}

/** Creator and admin access is granted statewide or nationwide only (requests and "Add access"). */
export const GRANT_LEVELS: ScopeLevel[] = [ScopeLevel.STATE, ScopeLevel.NATIONAL]

// The purview a creator request targets, emitted by PurviewSetter. regionIds are
// stateIds for STATE, countyIds for COUNTY; zipcodes for ZIP; both empty for NATIONAL.
export interface Purview {
  scopeLevel: ScopeLevel
  regionIds: number[]
  zipcodes: string[]
}

// Core Types
export interface User {
  id: number
  email: string
  // Null for a payment-first user until they complete their profile.
  phone: string | null
  zipcode: string | null
  access: AccessLevel
  isEnabled: boolean
  paidUntil: string | null
  // Cancelled: the membership ends at paidUntil and won't renew.
  cancelAtPeriodEnd: boolean
  profileComplete: boolean
  // The demo account (V42): when it ends and is deleted. Null for everyone else.
  demoUntil?: string | null
}

export interface CompleteProfileRequest {
  phone: string
  zipcode: string
}

export interface RoleAssignment {
  id: number
  userId: number
  role: AccessLevel
  pollTypeId: number | null
  stateId: number
  countyId: number
  zipcode: string
  enabled: boolean
  assignedAt: string
}

export interface CreatorRequest {
  id: number
  userId: number
  assignedAdminId: number | null
  status: RequestStatus
  reason: string
  scopeLevel: ScopeLevel
  stateIds: number[]
  regionLabel: string
  zipcodes: string[]
  pollTypeIds: number[]
  submittedAt: string
  processedAt: string | null
}

// Geographic Types
export interface State {
  id: number
  name: string
  initial: string
}

export interface County {
  id: number
  stateId: number
  name: string
}

export interface CountyZip {
  id: number
  countyId: number
  zipcode: string
}

// Poll Types
export interface PollType {
  id: number
  pollType: number
  name: string
}

/**
 * The poll types by number (poll_types.poll_type). The app picks forms and
 * behaviour by these, never by name (2026-12-05), so names can change: type 3
 * was "Referendum/Ballot Measure" and is now "Ballot Measure".
 */
export const POLL_TYPE = { ELECTION: 1, QUESTIONNAIRE: 2, BALLOT_MEASURE: 3, REFERENDUM: 4 } as const

/**
 * One ballot measure or referendum, as GET /api/polls/ballot-measures/{id}
 * returns it (V52, 2026-12-05). A referendum (pollTypeId 4) has no election,
 * its own area, and the ballot measures copied from it; a copy names the
 * referendum it came from.
 */
export interface BallotMeasureDetail {
  id: number
  pollTypeId: number
  creatorId: number
  electionId: number | null
  electionTitle: string | null
  title: string
  summary: string
  effectiveDate: string
  status: string
  closeDate: string | null
  referendum: boolean
  scopeLevel: ScopeLevel | null
  regionIds: number[]
  regionStateIds: number[]
  areaLabel: string | null
  copiedFromId: number | null
  copiedFromTitle: string | null
  copies: { id: number; electionId: number; electionTitle: string; status: string }[]
}

export interface Office {
  id: number
  desc: string
  dateCreated: string
  lastUpdated: string
}

// Election Types
export interface Election {
  id: number
  creatorId: number
  pollTypeId: number
  title: string
  date: string
  zipcode: string
  status: PollStatus
  closeDate: string | null
  dateSubmitted: string
}

export interface Candidate {
  id: number
  name: string
  affiliation: string
  officeId: number
  electionId: number
  createDate: string
}

export interface CandidateResponse {
  id: number
  userId: number
  candidateId: number
  response: boolean
  comment: string | null
  dateSubmitted: string
  lastModified: string | null
}

// Ballot Measure Types
export interface BallotMeasure {
  id: number
  creatorId: number
  pollTypeId: number
  title: string
  summary: string
  electionId: number
  effectiveDate: string
  status: PollStatus
  closeDate: string | null
  dateCreated: string
  lastUpdated: string
}

export interface BallotResponse {
  id: number
  measureId: number
  userId: number
  response: boolean
  comment: string | null
  dateSubmitted: string
  lastModified: string | null
}

// Questionnaire Types
export interface Questionnaire {
  id: number
  creatorId: number
  pollTypeId: number
  title: string
  summary: string
  status: PollStatus
  closeDate: string | null
  createDate: string
  submitDate: string | null
}

export interface QuestionnaireDomain {
  id: number
  questionnaireId: number
  stateId: number
  countyId: number
  zipcode: string
}

export interface Question {
  id: number
  questionnaireId: number
  question: string
}

export interface QuestionResponse {
  id: number
  questionId: number
  response: string
  userId: number
  comment: string | null
  dateSubmitted: string
  lastModified: string | null
}

// Search / Filter Types
export interface PollSearchFilters {
  zipcode?: string
  candidateName?: string
  referendumTitle?: string
  pollTitle?: string
  creatorName?: string
}

// Auth Types — magic-link sign-in (no passwords)
// phone + zipcode are only required when registering a new email.
export interface MagicLinkRequest {
  email: string
  phone?: string
  zipcode?: string
  /** Cloudflare Turnstile token, when the bot check is on. */
  turnstileToken?: string
}

export interface MagicLinkRedeemRequest {
  token: string
}

export interface AuthResponse {
  token: string
  user: User
}
