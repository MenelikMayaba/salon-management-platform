export interface ModuleDefinition {
  id: string;
  title: string;
  path: string;
  section: string;
  summary: string;
  capabilities: string[];
  roles?: string[];
}
